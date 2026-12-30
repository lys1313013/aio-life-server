package top.aiolife.scheduling.service;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import org.springframework.scheduling.support.CronExpression;
import top.aiolife.scheduling.pojo.entity.ScheduledJobEntity;
import top.aiolife.scheduling.pojo.req.ScheduledJobUpdateReq;

/** 按北京时间计算日历计划，间隔任务不补跑错过的周期。 */
public final class ScheduledJobRules {
    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private ScheduledJobRules() {}

    public static String validate(ScheduledJobUpdateReq req) {
        if ("CRON".equals(req.getScheduleType())) {
            if (req.getIntervalMs() != null || req.getInitialDelayMs() != null) {
                throw new IllegalArgumentException("Cron 任务不能设置间隔和首次延迟");
            }
            return validateCron(req.getCron());
        }
        if (!"FIXED_DELAY".equals(req.getScheduleType()) && !"FIXED_RATE".equals(req.getScheduleType())) {
            throw new IllegalArgumentException("调度方式无效");
        }
        if (req.getCron() != null
                || req.getIntervalMs() == null
                || req.getIntervalMs() < 1000
                || req.getInitialDelayMs() == null
                || req.getInitialDelayMs() < 0) {
            throw new IllegalArgumentException("间隔任务须清空 Cron，间隔至少 1 秒，首次延迟不能为负");
        }
        return null;
    }

    public static Instant nextInterval(ScheduledJobEntity row, Instant planned, Instant completed) {
        int interval = row.getIntervalMs();
        if ("FIXED_RATE".equals(row.getScheduleType())) {
            long elapsed = Math.max(0, Duration.between(planned, completed).toMillis());
            return planned.plusMillis((elapsed / interval + 1) * interval);
        }
        return completed.plusMillis(interval);
    }

    public static String validateCron(String value) {
        if (value == null || value.isBlank() || value.length() > 100) {
            throw new IllegalArgumentException("请输入有效的 Cron 表达式");
        }
        String cron = value.trim().replaceAll("\\s+", " ");
        String[] fields = cron.split(" ");
        if (fields.length != 6 || !fields[0].matches("[0-9]|[1-5][0-9]")) {
            throw new IllegalArgumentException("使用六段 Cron，秒必须为 0～59 的单个整数（每分钟最多一次）");
        }
        try {
            if (CronExpression.parse(cron).next(ZonedDateTime.now(ZONE)) == null) {
                throw new IllegalArgumentException("Cron 没有可执行的未来时间");
            }
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Cron 表达式无效或没有未来执行时间", exception);
        }
        return cron;
    }
}
