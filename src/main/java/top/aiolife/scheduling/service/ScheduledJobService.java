package top.aiolife.scheduling.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.core.resq.PageResp;
import top.aiolife.scheduling.convertor.ScheduledJobConvertor;
import top.aiolife.scheduling.mapper.ScheduledJobLogMapper;
import top.aiolife.scheduling.mapper.ScheduledJobMapper;
import top.aiolife.scheduling.pojo.entity.ScheduledJobEntity;
import top.aiolife.scheduling.pojo.entity.ScheduledJobLogEntity;
import top.aiolife.scheduling.pojo.req.ScheduledJobUpdateReq;
import top.aiolife.scheduling.pojo.vo.ScheduledJobLogVO;
import top.aiolife.scheduling.pojo.vo.ScheduledJobVO;

@Service
@RequiredArgsConstructor
public class ScheduledJobService {
    private final ScheduledJobMapper jobs;
    private final ScheduledJobLogMapper logs;
    private final ScheduledJobRegistry registry;
    private final ApplicationEventPublisher events;
    private final Environment environment;

    @Value("${aio.life.scheduling.enabled:true}")
    private boolean schedulerEnabled;

    private volatile Instant started = Instant.now();

    /** 首次注册后以数据库为准，不覆盖管理员修改或软删除。 */
    public void initializeDefaults() {
        started = Instant.now();
        seed(ScheduledJobRegistry.ACHIEVEMENTS, "成就图鉴回算", "0 45 23 * * ?");
        seed(ScheduledJobRegistry.WEEKLY, "一周生活分析", "0 0 8 ? * MON");
        seed(
                ScheduledJobRegistry.HOME_REMINDER,
                "首页卡片提醒",
                environment.getProperty("aio.life.server.home-card-reminder-cron", "0 30 23 * * ?"));
        for (var job : registry.polling()) {
            if (exists(job.code())) {
                continue;
            }
            int interval = job.property() == null
                    ? job.intervalMs()
                    : environment.getProperty(job.property(), Integer.class, job.intervalMs());
            if (interval < 1000) {
                throw new IllegalArgumentException(job.property() + " 不能小于 1000 毫秒");
            }
            var row = new ScheduledJobEntity();
            row.setJobCode(job.code());
            row.setName(job.name());
            row.setScheduleType("FIXED_DELAY");
            row.setIntervalMs(interval);
            row.setInitialDelayMs(job.initialDelayMs());
            row.setIsEnabled(1);
            row.setRevision(0);
            row.fillCreateCommonField(null);
            jobs.insertIfAbsent(row);
        }
    }

    private boolean exists(String code) {
        return jobs.selectCount(new LambdaQueryWrapper<ScheduledJobEntity>().eq(ScheduledJobEntity::getJobCode, code))
                > 0;
    }

    private void seed(String code, String name, String cron) {
        if (exists(code)) {
            return;
        }
        var row = new ScheduledJobEntity();
        row.setJobCode(code);
        row.setName(name);
        row.setCron("-".equals(cron) ? "0 30 23 * * ?" : ScheduledJobRules.validateCron(cron));
        row.setIsEnabled(!"-".equals(cron) ? 1 : 0);
        row.setRevision(0);
        row.fillCreateCommonField(null);
        jobs.insertIfAbsent(row);
    }

    public ScheduledJobEntity require(Long id) {
        var row = jobs.selectById(id);
        if (row == null) {
            throw new IllegalArgumentException("定时任务不存在");
        }
        registry.requireKnown(row.getJobCode());
        return row;
    }

    public List<ScheduledJobVO> list() {
        return jobs
                .selectList(new LambdaQueryWrapper<ScheduledJobEntity>()
                        .in(ScheduledJobEntity::getJobCode, registry.codes())
                        .orderByAsc(ScheduledJobEntity::getId))
                .stream()
                .map(this::toVO)
                .toList();
    }

    @Transactional
    public ScheduledJobVO update(Long id, ScheduledJobUpdateReq req, Long operator) {
        require(id);
        String cron = ScheduledJobRules.validate(req);
        if (req.getIsEnabled() == null || req.getRevision() == null || req.getRevision() < 0) {
            throw new IllegalArgumentException("启用状态和配置版本必填");
        }
        int changed = jobs.update(
                null,
                new LambdaUpdateWrapper<ScheduledJobEntity>()
                        .eq(ScheduledJobEntity::getId, id)
                        .eq(ScheduledJobEntity::getRevision, req.getRevision())
                        .set(ScheduledJobEntity::getScheduleType, req.getScheduleType())
                        .set(ScheduledJobEntity::getIntervalMs, req.getIntervalMs())
                        .set(ScheduledJobEntity::getInitialDelayMs, req.getInitialDelayMs())
                        .set(
                                ScheduledJobEntity::getNextTriggerTime,
                                cron == null && req.getIsEnabled() == 1 ? firstRun(req.getInitialDelayMs()) : null)
                        .set(ScheduledJobEntity::getCron, cron)
                        .set(ScheduledJobEntity::getIsEnabled, req.getIsEnabled())
                        .set(ScheduledJobEntity::getRevision, Math.addExact(req.getRevision(), 1))
                        .set(ScheduledJobEntity::getUpdateUser, operator)
                        .set(ScheduledJobEntity::getUpdateTime, LocalDateTime.now(ScheduledJobRules.ZONE)));
        if (changed == 0) {
            throw new IllegalArgumentException("配置已被修改，请刷新后重试");
        }
        events.publishEvent(new ScheduledJobChanged(id));
        return toVO(require(id));
    }

    public PageResp<ScheduledJobLogVO> logs(Long id, int page, int pageSize) {
        require(id);
        if (page < 1 || pageSize < 1 || pageSize > 100) {
            throw new IllegalArgumentException("分页参数无效");
        }
        var result = logs.selectPage(
                new Page<>(page, pageSize),
                new LambdaQueryWrapper<ScheduledJobLogEntity>()
                        .eq(ScheduledJobLogEntity::getJobId, id)
                        .orderByDesc(ScheduledJobLogEntity::getStartTime, ScheduledJobLogEntity::getId));
        return PageResp.of(
                result.getRecords().stream()
                        .map(ScheduledJobConvertor.INSTANCE::toLogVO)
                        .toList(),
                result.getTotal());
    }

    public LocalDateTime preview(ScheduledJobUpdateReq req) {
        String cron = ScheduledJobRules.validate(req);
        return cron == null ? firstRun(req.getInitialDelayMs()) : nextCron(cron);
    }

    private LocalDateTime firstRun(int delayMs) {
        return LocalDateTime.ofInstant(Instant.now().plusMillis(delayMs), ScheduledJobRules.ZONE);
    }

    private LocalDateTime nextCron(String cron) {
        var next = CronExpression.parse(cron).next(ZonedDateTime.now(ScheduledJobRules.ZONE));
        return next == null ? null : next.toLocalDateTime();
    }

    Instant firstInterval(ScheduledJobEntity row) {
        Instant earliest = started.plusMillis(row.getInitialDelayMs());
        if (row.getNextTriggerTime() == null) {
            return earliest;
        }
        Instant due = row.getNextTriggerTime().atZone(ScheduledJobRules.ZONE).toInstant();
        return due.isBefore(earliest) ? earliest : due;
    }

    void advance(ScheduledJobEntity row, Instant next) {
        jobs.advance(row.getId(), row.getRevision(), LocalDateTime.ofInstant(next, ScheduledJobRules.ZONE));
    }

    private ScheduledJobVO toVO(ScheduledJobEntity row) {
        var vo = ScheduledJobConvertor.INSTANCE.toVO(row);
        vo.setSchedulerEnabled(schedulerEnabled);
        if (schedulerEnabled && Integer.valueOf(1).equals(row.getIsEnabled())) {
            vo.setNextExecutionTime(
                    row.getCron() == null
                            ? LocalDateTime.ofInstant(firstInterval(row), ScheduledJobRules.ZONE)
                            : nextCron(row.getCron()));
        }
        return vo;
    }
}
