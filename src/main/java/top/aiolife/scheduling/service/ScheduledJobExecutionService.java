package top.aiolife.scheduling.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import top.aiolife.core.lock.DistributedLockExecutor;
import top.aiolife.scheduling.mapper.ScheduledJobLogMapper;
import top.aiolife.scheduling.pojo.entity.ScheduledJobEntity;
import top.aiolife.scheduling.pojo.entity.ScheduledJobLogEntity;

/** 自动、手动共用互斥入口；数据库唯一触发键防止同一计划时点先后重复执行。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScheduledJobExecutionService {
    private final ScheduledJobService jobs;
    private final ScheduledJobLogMapper logs;
    private final ScheduledJobRegistry registry;
    private final DistributedLockExecutor locks;
    private final String instanceId = UUID.randomUUID().toString();

    /** 间隔任务返回各实例共享的下次计划时间，计算和写回均在执行锁内完成。 */
    public Instant execute(ScheduledJobEntity expected, Instant scheduled, Long operator) {
        var next = new AtomicReference<Instant>();
        boolean acquired = locks.tryRun(lockKey(expected.getId()), () -> {
            var current = jobs.require(expected.getId());
            if (scheduled != null
                    && (!Integer.valueOf(1).equals(current.getIsEnabled())
                            || !Objects.equals(expected.getRevision(), current.getRevision()))) {
                return;
            }
            if (scheduled == null || current.getCron() != null) {
                executeLogged(current, scheduled, operator);
                return;
            }
            // 其他实例可能已经完成本轮，锁内复核进度，不能只依赖本机定时器。
            Instant due = current.getNextTriggerTime() == null
                    ? scheduled
                    : current.getNextTriggerTime()
                            .atZone(ScheduledJobRules.ZONE)
                            .toInstant();
            if (due.isAfter(Instant.now())) {
                next.set(due);
                return;
            }
            try {
                executeLogged(current, due, null);
            } finally {
                var time = ScheduledJobRules.nextInterval(current, due, Instant.now());
                jobs.advance(current, time);
                next.set(time);
            }
        });
        if (!acquired && !quiet(expected, scheduled)) {
            skipped(expected, scheduled, operator, "同一任务正在执行，本次跳过");
        }
        return next.get();
    }

    private boolean quiet(ScheduledJobEntity job, Instant scheduled) {
        return scheduled != null && job.getIntervalMs() != null && job.getIntervalMs() <= 60000;
    }

    private void executeLogged(ScheduledJobEntity current, Instant scheduled, Long operator) {
        boolean quiet = quiet(current, scheduled);
        var entry = entry(current, scheduled, operator);
        if (!quiet) {
            // 持有执行锁，尚未创建本次日志，已有 RUNNING 均为遗留记录。
            interruptRunning(current.getId(), new LambdaUpdateWrapper<>());
            entry.setTriggerKey(scheduled == null ? UUID.randomUUID().toString() : "AUTO:" + scheduled.toEpochMilli());
            entry.setStatus("RUNNING");
            if (logs.insertIfAbsent(entry) == 0) {
                return;
            }
        }
        long started = System.nanoTime();
        String status = "SUCCESS";
        String message = "业务方法执行完成；通知投递结果以通知记录为准";
        try {
            registry.execute(current.getJobCode());
        } catch (Exception exception) {
            // 不把外部响应、账号或密钥写入管理页面；详细堆栈通过日志 ID 关联服务日志。
            log.error("定时任务失败 jobCode={}, logId={}", current.getJobCode(), entry.getId(), exception);
            status = "FAILED";
            message = "执行失败（" + exception.getClass().getSimpleName() + "），请按日志 ID 查看服务日志";
        }
        // 高频自动轮询只在失败时追加日志，避免每秒写入大量空转记录。
        if (quiet) {
            if ("FAILED".equals(status)) {
                entry.setTriggerKey(UUID.randomUUID().toString());
                entry.setStatus(status);
                entry.setMessage(message);
                entry.setEndTime(LocalDateTime.now(ScheduledJobRules.ZONE));
                entry.setDurationMs((System.nanoTime() - started) / 1_000_000);
                logs.insert(entry);
            }
            return;
        }
        finish(entry.getId(), status, message, started);
    }

    public void skipped(ScheduledJobEntity job, Instant scheduled, Long operator, String reason) {
        var entry = entry(job, scheduled, operator);
        entry.setTriggerKey(UUID.randomUUID().toString());
        entry.setStatus("SKIPPED");
        entry.setEndTime(entry.getStartTime());
        entry.setDurationMs(0L);
        entry.setMessage(reason);
        logs.insert(entry);
    }

    /** 锁服务等基础设施异常也形成可见记录；数据库自身不可用时由服务日志兜底。 */
    public void infrastructureFailed(ScheduledJobEntity job, Instant scheduled, Long operator) {
        var entry = entry(job, scheduled, operator);
        entry.setTriggerKey(UUID.randomUUID().toString());
        entry.setStatus("FAILED");
        entry.setEndTime(entry.getStartTime());
        entry.setMessage("执行基础设施异常，业务结果需核查，请按日志 ID 和任务 ID 查看服务日志");
        logs.insert(entry);
    }

    /**
     * 刷新不能占用执行锁，否则同时到达的业务会被跳过。先取日志快照再观察锁：
     * 执行者从插入 RUNNING 到保存终态始终持锁；观察到空闲后，新执行只会使用新的日志 ID。
     * 条件更新仅处理快照内仍为 RUNNING 的记录，保留并发写入的终态。
     */
    public void recover(List<Long> jobIds) {
        if (jobIds.isEmpty()) {
            return;
        }
        var candidates = logs
                .selectList(new LambdaQueryWrapper<ScheduledJobLogEntity>()
                        .select(ScheduledJobLogEntity::getJobId, ScheduledJobLogEntity::getId)
                        .in(ScheduledJobLogEntity::getJobId, jobIds)
                        .eq(ScheduledJobLogEntity::getStatus, "RUNNING"))
                .stream()
                .collect(Collectors.groupingBy(
                        ScheduledJobLogEntity::getJobId,
                        Collectors.mapping(ScheduledJobLogEntity::getId, Collectors.toList())));
        candidates.forEach((id, logIds) -> {
            try {
                if (locks.isLocked(lockKey(id))) {
                    return;
                }
            } catch (RuntimeException unavailable) {
                log.warn("无法确认执行锁状态，保留任务日志等待下次检查 jobId={}", id, unavailable);
                return;
            }
            interruptRunning(
                    id, new LambdaUpdateWrapper<ScheduledJobLogEntity>().in(ScheduledJobLogEntity::getId, logIds));
        });
    }

    private void interruptRunning(Long id, LambdaUpdateWrapper<ScheduledJobLogEntity> update) {
        logs.update(
                null,
                update.eq(ScheduledJobLogEntity::getJobId, id)
                        .eq(ScheduledJobLogEntity::getStatus, "RUNNING")
                        .set(ScheduledJobLogEntity::getStatus, "INTERRUPTED")
                        .set(ScheduledJobLogEntity::getMessage, "执行锁已释放但未记录完成，结果未知，请核查后再手动执行")
                        .set(ScheduledJobLogEntity::getEndTime, LocalDateTime.now(ScheduledJobRules.ZONE))
                        .set(ScheduledJobLogEntity::getUpdateTime, LocalDateTime.now(ScheduledJobRules.ZONE)));
    }

    private ScheduledJobLogEntity entry(ScheduledJobEntity job, Instant scheduled, Long operator) {
        var entry = new ScheduledJobLogEntity();
        entry.fillCreateCommonField(operator);
        entry.setJobId(job.getId());
        entry.setTriggerType(scheduled == null ? "MANUAL" : "AUTO");
        entry.setScheduledTime(scheduled == null ? null : LocalDateTime.ofInstant(scheduled, ScheduledJobRules.ZONE));
        entry.setStartTime(LocalDateTime.now(ScheduledJobRules.ZONE));
        entry.setInstanceId(instanceId);
        return entry;
    }

    private void finish(Long id, String status, String message, long started) {
        logs.update(
                null,
                new LambdaUpdateWrapper<ScheduledJobLogEntity>()
                        .eq(ScheduledJobLogEntity::getId, id)
                        .eq(ScheduledJobLogEntity::getStatus, "RUNNING")
                        .set(ScheduledJobLogEntity::getStatus, status)
                        .set(ScheduledJobLogEntity::getMessage, message)
                        .set(ScheduledJobLogEntity::getEndTime, LocalDateTime.now(ScheduledJobRules.ZONE))
                        .set(ScheduledJobLogEntity::getDurationMs, (System.nanoTime() - started) / 1_000_000)
                        .set(ScheduledJobLogEntity::getUpdateTime, LocalDateTime.now(ScheduledJobRules.ZONE)));
    }

    private String lockKey(Long id) {
        return "scheduled-job:execution:" + id;
    }
}
