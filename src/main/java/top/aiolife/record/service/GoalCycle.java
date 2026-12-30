package top.aiolife.record.service;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import tools.jackson.databind.ObjectMapper;
import top.aiolife.record.pojo.entity.GoalEntity;
import top.aiolife.record.pojo.req.GoalConditionReq;
import top.aiolife.statistics.pojo.req.StatisticMeasureReq;

/** type 决定自然周期，生效日只截断首期。按天间隔的中间日期无需执行。 */
public record GoalCycle(
        int interval,
        String scope,
        List<Integer> dates,
        List<LocalDate> excluded,
        String mode,
        int required,
        List<GoalConditionReq> conditions) {
    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final Set<String> SCOPES = Set.of("all", "work", "rest", "holiday", "weekdays", "monthdays");

    public record Period(LocalDate start, LocalDate end, boolean scheduled) {}

    public static GoalCycle parse(ObjectMapper json, GoalEntity goal) {
        GoalCycle rule;
        try {
            rule = json.readValue(goal.getCycleRule(), GoalCycle.class);
        } catch (RuntimeException error) {
            throw new IllegalArgumentException("周期规则格式无效");
        }
        if (rule == null
                || goal.getType() == null
                || goal.getType() < 1
                || goal.getType() > 6
                || goal.getStartDate() == null
                || goal.getEndDate() != null && goal.getEndDate().isBefore(goal.getStartDate())
                || rule.interval < 1
                || rule.interval > 365
                || rule.scope == null
                || !SCOPES.contains(rule.scope)
                || rule.mode == null
                || !Set.of("total", "days", "rate").contains(rule.mode)
                || rule.conditions == null
                || rule.conditions.isEmpty()
                || rule.conditions.size() > 10
                || rule.required < 1
                || rule.required > rule.conditions.size()
                || rule.excluded == null
                || rule.excluded.stream().anyMatch(d -> d == null)
                || rule.dates == null
                || !"gte".equals(goal.getTargetOperator())) {
            throw new IllegalArgumentException("请检查周期、起止日期和达标条件");
        }
        if (rule.scope.equals("weekdays") || rule.scope.equals("monthdays")) {
            int max = rule.scope.equals("weekdays") ? 7 : 32;
            if (rule.dates.isEmpty() || rule.dates.stream().anyMatch(d -> d == null || d < 1 || d > max)) {
                throw new IllegalArgumentException("请选择有效日期");
            }
        }
        boolean manual = "manual".equals(goal.getProgressMode());
        if (!manual && !"view".equals(goal.getProgressMode()) || manual && rule.conditions.size() != 1) {
            throw new IllegalArgumentException("周期目标仅支持手动记录或统计视图");
        }
        var keys = new HashSet<StatisticMeasureReq>();
        for (var condition : rule.conditions) {
            if (condition == null
                    || condition.value() == null
                    || condition.value().signum() <= 0
                    || manual != (condition.measure() == null)) {
                throw new IllegalArgumentException("请检查统计来源及单项要求");
            }
            GoalProgressEvaluator.validateNumber(condition.value());
            if (!keys.add(condition.measure())) {
                throw new IllegalArgumentException("请勿重复添加同一指标");
            }
        }
        BigDecimal target = goal.getTargetValue();
        if (target == null
                || target.signum() <= 0
                || rule.mode.equals("rate") && target.compareTo(BigDecimal.valueOf(100)) > 0
                || rule.mode.equals("days") && target.stripTrailingZeros().scale() > 0
                || rule.mode.equals("total")
                        && target.compareTo(
                                        rule.conditions.size() == 1
                                                ? rule.conditions.getFirst().value()
                                                : BigDecimal.valueOf(rule.required))
                                != 0) {
            throw new IllegalArgumentException("请检查目标值、达标天数或百分比");
        }
        int limit = switch (goal.getType()) {
            case 3 -> 120;
            case 4 -> 40;
            case 5 -> 20;
            case 6 -> 10;
            default -> 365;
        };
        if (rule.interval > limit) {
            throw new IllegalArgumentException("单个统计周期不能超过十年");
        }
        return rule;
    }

    public Period period(GoalEntity goal, LocalDate date) {
        LocalDate first = goal.getStartDate().toLocalDate();
        LocalDate last =
                goal.getEndDate() == null ? LocalDate.MAX : goal.getEndDate().toLocalDate();
        LocalDate day = date.isBefore(first) ? first : date.isAfter(last) ? last : date;
        if (goal.getType() == 1) {
            return new Period(day, day, ChronoUnit.DAYS.between(first, day) % interval == 0);
        }
        LocalDate start;
        LocalDate next;
        if (goal.getType() == 2) {
            LocalDate monday = first.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            start = monday.plusWeeks(ChronoUnit.WEEKS.between(monday, day) / interval * interval);
            next = start.plusWeeks(interval);
        } else {
            int months = switch (goal.getType()) {
                case 3 -> 1;
                case 4 -> 3;
                case 5 -> 6;
                default -> 12;
            };
            LocalDate anchor = first.withDayOfMonth(1).minusMonths((first.getMonthValue() - 1) % months);
            int width = months * interval;
            start = anchor.plusMonths(ChronoUnit.MONTHS.between(anchor, day) / width * width);
            next = start.plusMonths(width);
        }
        return new Period(start.isBefore(first) ? first : start, next.isAfter(last) ? last : next.minusDays(1), true);
    }

    public boolean calendarRequired() {
        return scope.equals("work") || scope.equals("rest") || scope.equals("holiday");
    }

    public boolean includes(LocalDate day, Integer kind) {
        if (excluded.contains(day)) {
            return false;
        }
        if (calendarRequired() && (kind == null || kind < 0 || kind > 3)) {
            throw new IllegalArgumentException("工作日历缺失 " + day);
        }
        return switch (scope) {
            case "work" -> kind == 0 || kind == 3;
            case "rest" -> kind == 1 || kind == 2;
            case "holiday" -> kind == 2;
            case "weekdays" -> dates.contains(day.getDayOfWeek().getValue());
            case "monthdays" ->
                dates.contains(day.getDayOfMonth()) || dates.contains(32) && day.getDayOfMonth() == day.lengthOfMonth();
            default -> true;
        };
    }
}
