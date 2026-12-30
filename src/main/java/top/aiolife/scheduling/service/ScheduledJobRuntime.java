package top.aiolife.scheduling.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicReference;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import top.aiolife.scheduling.mapper.ScheduledJobMapper;
import top.aiolife.scheduling.pojo.entity.ScheduledJobEntity;

/** 每个自动任务至多一个同步回调，配置刷新和手动执行使用独立线程。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ScheduledJobRuntime {
    private final ScheduledJobMapper mapper;
    private final ScheduledJobService service;
    private final ScheduledJobExecutionService execution;
    private final ScheduledJobRegistry registry;
    private final ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
    private final ThreadPoolTaskScheduler refresher = new ThreadPoolTaskScheduler();
    private final ThreadPoolTaskExecutor workers = new ThreadPoolTaskExecutor();
    private final Map<Long, Registration> registrations = new HashMap<>();

    @Value("${aio.life.scheduling.enabled:true}")
    private boolean enabled;

    private volatile boolean ready;

    private record Registration(Integer revision, ScheduledFuture<?> future) {}

    @PostConstruct
    public void initialize() {
        refresher.setThreadNamePrefix("schedule-refresh-");
        refresher.initialize();
        scheduler.setPoolSize(registry.codes().size());
        scheduler.setThreadNamePrefix("managed-schedule-");
        scheduler.setWaitForTasksToCompleteOnShutdown(true);
        scheduler.setAwaitTerminationSeconds(30);
        scheduler.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        scheduler.setRemoveOnCancelPolicy(true);
        scheduler.initialize();
        workers.setCorePoolSize(2);
        workers.setMaxPoolSize(2);
        workers.setQueueCapacity(0);
        workers.setThreadNamePrefix("managed-job-");
        workers.setWaitForTasksToCompleteOnShutdown(true);
        workers.setAwaitTerminationSeconds(30);
        workers.initialize();
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        service.initializeDefaults();
        ready = true;
        if (!enabled) {
            return;
        }
        refresh();
        var interval = Duration.ofSeconds(15);
        refresher.scheduleWithFixedDelay(this::refresh, Instant.now().plus(interval), interval);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void changed(ScheduledJobChanged event) {
        // 数据已提交；局部调度异常只记录并由周期刷新重试，不能向客户端伪报保存失败。
        try {
            refresh(false);
        } catch (Exception exception) {
            log.error("任务配置已保存，调度刷新待重试", exception);
        }
    }

    public void refresh() {
        refresh(true);
    }

    private synchronized void refresh(boolean checkLogs) {
        if (!ready || !enabled) {
            return;
        }
        var rows = mapper.selectList(
                new LambdaQueryWrapper<ScheduledJobEntity>().in(ScheduledJobEntity::getJobCode, registry.codes()));
        var remaining = new HashSet<>(registrations.keySet());
        for (var row : rows) {
            remaining.remove(row.getId());
            var existing = registrations.get(row.getId());
            if (!Integer.valueOf(1).equals(row.getIsEnabled())) {
                cancel(row.getId());
                continue;
            }
            if (existing != null
                    && Objects.equals(existing.revision(), row.getRevision())
                    && !existing.future().isDone()) {
                continue;
            }
            cancel(row.getId());
            try {
                var future = schedule(row);
                if (future != null) {
                    registrations.put(row.getId(), new Registration(row.getRevision(), future));
                }
            } catch (RuntimeException error) {
                log.error("任务排期失败，等待下次刷新 jobId={}", row.getId(), error);
            }
        }
        remaining.forEach(this::cancel);
        // 配置提交后的回调只重排触发器，避免在已提交事务中写日志。
        if (checkLogs) {
            execution.recover(rows.stream().map(ScheduledJobEntity::getId).toList());
        }
    }

    private ScheduledFuture<?> schedule(ScheduledJobEntity row) {
        var planned = new AtomicReference<Instant>();
        if (row.getCron() != null) {
            var cron = new CronTrigger(ScheduledJobRules.validateCron(row.getCron()), ScheduledJobRules.ZONE);
            return scheduler.schedule(() -> execute(row, planned.get(), null), context -> {
                Instant next = cron.nextExecution(context);
                planned.set(next);
                return next;
            });
        }
        planned.set(service.firstInterval(row));
        // 等业务真正返回再排下一次。锁冲突或基础设施故障时也避免紧密重试。
        return scheduler.schedule(
                () -> {
                    Instant next = execute(row, planned.get(), null);
                    planned.set(
                            next != null ? next : ScheduledJobRules.nextInterval(row, planned.get(), Instant.now()));
                },
                context -> planned.get());
    }

    public void runNow(Long id, Long operator) {
        if (!ready || !enabled) {
            throw new IllegalArgumentException("当前服务未开启任务调度");
        }
        var row = service.require(id);
        try {
            workers.execute(() -> execute(row, null, operator));
        } catch (TaskRejectedException exception) {
            throw new IllegalArgumentException("任务执行器忙，请稍后重试");
        }
    }

    private Instant execute(ScheduledJobEntity row, Instant scheduled, Long operator) {
        try {
            return execution.execute(row, scheduled, operator);
        } catch (Exception exception) {
            log.error("任务执行基础设施异常 jobId={}", row.getId(), exception);
            try {
                execution.infrastructureFailed(row, scheduled, operator);
            } catch (Exception recordFailure) {
                log.error("任务异常记录写入失败 jobId={}", row.getId(), recordFailure);
            }
            return null;
        }
    }

    private void cancel(Long id) {
        var old = registrations.remove(id);
        if (old != null) {
            old.future().cancel(false);
        }
    }

    @PreDestroy
    public synchronized void close() {
        ready = false;
        registrations.values().forEach(item -> item.future().cancel(false));
        registrations.clear();
        refresher.shutdown();
        scheduler.shutdown();
        workers.shutdown();
    }
}
