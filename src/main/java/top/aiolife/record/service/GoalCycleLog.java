package top.aiolife.record.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import tools.jackson.databind.ObjectMapper;
import top.aiolife.record.pojo.entity.GoalEntity;
import top.aiolife.record.pojo.enums.ProgressStatusEnum;

/** 只保存无法由业务记录重建的输入，按实际日期回放。 */
record GoalCycleLog(Map<LocalDate, BigDecimal> entries, List<Pause> pauses, List<Revision> revisions) {
    record Pause(LocalDate start, LocalDate resume) {}

    record Revision(
            LocalDate until,
            String rule,
            String source,
            BigDecimal target,
            int type,
            LocalDateTime start,
            LocalDateTime end) {}

    static GoalCycleLog read(ObjectMapper json, GoalEntity goal) {
        return goal.getCycleLog() == null
                ? new GoalCycleLog(new TreeMap<>(), new ArrayList<>(), new ArrayList<>())
                : json.readValue(goal.getCycleLog(), GoalCycleLog.class);
    }

    boolean paused(LocalDate day) {
        return pauses.stream().anyMatch(p -> !day.isBefore(p.start) && (p.resume == null || day.isBefore(p.resume)));
    }

    static void update(ObjectMapper json, GoalEntity goal, GoalEntity old) {
        LocalDate today = LocalDate.now(GoalCycle.ZONE);
        GoalCycleLog log = read(json, old == null ? goal : old);
        if (old != null && old.getCycleRule() != null) {
            GoalCycle previous = GoalCycle.parse(json, old);
            if (!previous.equals(GoalCycle.parse(json, goal))
                    || !old.getType().equals(goal.getType())
                    || !Objects.equals(old.getStartDate(), goal.getStartDate())
                    || !Objects.equals(old.getEndDate(), goal.getEndDate())
                    || old.getTargetValue().compareTo(goal.getTargetValue()) != 0) {
                LocalDate boundary = previous.period(old, today).start();
                if (boundary.isAfter(old.getStartDate().toLocalDate())
                        && (log.revisions.isEmpty() || boundary.isAfter(log.revisions.getLast().until))) {
                    log.revisions.add(new Revision(
                            boundary,
                            old.getCycleRule(),
                            old.getProgressMode(),
                            old.getTargetValue(),
                            old.getType(),
                            old.getStartDate(),
                            old.getEndDate()));
                }
            }
        }
        boolean open = !log.pauses.isEmpty() && log.pauses.getLast().resume == null;
        var status = goal.getStatus() == null && old != null ? old.getStatus() : goal.getStatus();
        boolean pause = status == ProgressStatusEnum.ON_HOLD || status == ProgressStatusEnum.COMPLETED;
        if (open && !pause) {
            Pause latest = log.pauses.removeLast();
            if (latest.start.isBefore(today)) {
                log.pauses.add(new Pause(latest.start, today));
            }
        }
        if (!open && pause) {
            log.pauses.add(new Pause(today, null));
        }
        goal.setCycleLog(json.writeValueAsString(log));
    }

    /** 返回所查规则生效的首日，防止换周期后重复计算已结算日期。 */
    LocalDate apply(GoalEntity copy, LocalDate day) {
        LocalDate since = null;
        for (var revision : revisions) {
            if (day.isBefore(revision.until)) {
                copy.setCycleRule(revision.rule);
                copy.setProgressMode(revision.source);
                copy.setTargetValue(revision.target);
                copy.setType(revision.type);
                copy.setStartDate(revision.start);
                var cap = revision.until.atStartOfDay().minusSeconds(1);
                copy.setEndDate(revision.end != null && revision.end.isBefore(cap) ? revision.end : cap);
                break;
            }
            since = revision.until;
        }
        return since;
    }
}
