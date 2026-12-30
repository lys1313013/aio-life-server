package top.aiolife.record.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;
import top.aiolife.core.exception.SecondaryLockRequiredException;
import top.aiolife.record.convertor.RecordApiConvertor;
import top.aiolife.record.mapper.IGoalMapper;
import top.aiolife.record.pojo.entity.GoalEntity;
import top.aiolife.record.pojo.enums.ProgressStatusEnum;
import top.aiolife.record.pojo.req.GoalCycleReq;
import top.aiolife.record.pojo.req.GoalEntryReq;
import top.aiolife.record.pojo.vo.GoalDayVO;
import top.aiolife.record.pojo.vo.GoalProgressPreviewVO;
import top.aiolife.record.pojo.vo.GoalVO;
import top.aiolife.statistics.pojo.req.StatisticMeasureReq;
import top.aiolife.statistics.pojo.req.StatisticQueryReq;
import top.aiolife.statistics.pojo.vo.StatisticDayVO;
import top.aiolife.statistics.service.StatisticQueryService;
import top.aiolife.statistics.service.StatisticQueryService.GoalBatch;
import top.aiolife.system.mapper.IWorkCalendarMapper;
import top.aiolife.system.pojo.entity.WorkCalendarEntity;

/** 以业务日期重算本期或历史期，不落库自动结果，补录和撤销在下一次读取生效。 */
@Service
@RequiredArgsConstructor
public class GoalCycleService {
    private final IGoalMapper goals;
    private final StatisticQueryService statistics;
    private final IWorkCalendarMapper calendar;
    private final ObjectMapper json;

    public void validate(long userId, GoalCycleReq rule, StatisticMeasureReq single) {
        if (single != null) {
            statistics.validate(userId, single);
        }
        if (rule == null) {
            return;
        }
        var seen = new HashSet<StatisticQueryService.MeasureKey>();
        for (var condition : rule.conditions()) {
            if (condition.measure() != null) {
                statistics.validate(userId, condition.measure(), seen);
            }
        }
    }

    public GoalVO preview(GoalEntity goal) {
        if (goal.getCycleRule() == null) {
            throw new IllegalArgumentException("请配置周期规则");
        }
        return calculate(goal, LocalDate.now(GoalCycle.ZONE), false);
    }

    /** 指定日期范围只统计一次，保留起止日和严格超过的原有语义。 */
    public GoalProgressPreviewVO single(GoalEntity goal) {
        return GoalProgressEvaluator.previewResult(goal, singleValue(goal, null), json.createObjectNode());
    }

    private BigDecimal singleValue(GoalEntity goal, GoalBatch batch) {
        var measure = json.readValue(goal.getViewMeasure(), StatisticMeasureReq.class);
        var input = new StatisticQueryReq(
                measure, goal.getStartDate().toLocalDate(), goal.getEndDate().toLocalDate(), "total", null);
        return statistics.query(goal.getUserId(), input, batch).value();
    }

    private record CalendarRange(LocalDate start, LocalDate end) {}

    private record Calculation(
            LocalDate today, GoalBatch batch, Map<CalendarRange, Map<LocalDate, Integer>> calendars) {
        Calculation(GoalBatch batch) {
            this(LocalDate.now(GoalCycle.ZONE), batch, new HashMap<>());
        }
    }

    /** 按原列表顺序计算。仅在本次调用内共享来源权限、视图定义、工作日历和相同统计。 */
    public List<GoalVO> currentAll(long userId, List<GoalEntity> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        if (rows.stream().anyMatch(goal -> !Long.valueOf(userId).equals(goal.getUserId()))) {
            throw new IllegalArgumentException("目标不属于当前用户");
        }
        var views = RecordApiConvertor.INSTANCE.toGoalVOList(rows);
        var codes = new HashSet<String>();
        for (var view : views) {
            if (view.getViewMeasure() != null) {
                codes.add(view.getViewMeasure().view());
            }
            var rule = view.getCycleRule();
            if (rule != null && rule.conditions() != null) {
                for (var condition : rule.conditions()) {
                    if (condition != null && condition.measure() != null) {
                        codes.add(condition.measure().view());
                    }
                }
            }
        }
        var calculation = new Calculation(codes.isEmpty() ? null : statistics.goalBatch(userId, codes));
        for (int i = 0; i < rows.size(); i++) {
            views.set(i, current(rows.get(i), views.get(i), calculation));
        }
        return views;
    }

    public GoalVO current(GoalEntity goal) {
        return current(goal, RecordApiConvertor.INSTANCE.toGoalVO(goal), new Calculation(null));
    }

    private GoalVO current(GoalEntity goal, GoalVO view, Calculation calculation) {
        if (goal.getCycleRule() == null && goal.getViewMeasure() == null) {
            return view;
        }
        try {
            if (goal.getViewMeasure() != null) {
                view.setCurrentValue(singleValue(goal, calculation.batch()));
                view.setProgressCheckedAt(LocalDateTime.now(GoalCycle.ZONE));
                return view;
            }
            return calculate(goal, calculation.today(), false, view, calculation);
        } catch (SecondaryLockRequiredException | ResponseStatusException | IllegalArgumentException error) {
            var failed = RecordApiConvertor.INSTANCE.toGoalVO(goal);
            failed.setProgressError(error instanceof IllegalArgumentException ? error.getMessage() : "请检查来源权限或解锁后重试");
            failed.setCurrentValue(null);
            return failed;
        }
    }

    private GoalEntity owned(long userId, long id) {
        GoalEntity row = goals.selectOne(Wrappers.<GoalEntity>lambdaQuery()
                .eq(GoalEntity::getUserId, userId)
                .eq(GoalEntity::getId, id)
                .eq(GoalEntity::getIsDeleted, 0));
        if (row == null || row.getCycleRule() == null) {
            throw new IllegalArgumentException("周期目标不存在或无权限");
        }
        return row;
    }

    public GoalVO period(long userId, long id, LocalDate date) {
        return calculate(owned(userId, id), date, true);
    }

    @Transactional
    public GoalVO record(long userId, long id, GoalEntryReq input) {
        if (goals.lockPinOwner(userId) == null) {
            throw new IllegalArgumentException("用户不存在");
        }
        GoalEntity goal = owned(userId, id);
        var log = GoalCycleLog.read(json, goal);
        var date = input.getDate();
        var view = calculate(goal, date, true);
        if (!"manual".equals(view.getProgressMode())
                || view.getPeriodDays().stream().noneMatch(d -> d.getDate().equals(date.toString()))) {
            throw new IllegalArgumentException("请选择可记录的有效日期");
        }
        log.entries().put(date, input.getValue());
        goals.update(
                null,
                Wrappers.<GoalEntity>lambdaUpdate()
                        .eq(GoalEntity::getId, id)
                        .eq(GoalEntity::getUserId, userId)
                        .eq(GoalEntity::getIsDeleted, 0)
                        .set(GoalEntity::getCycleLog, json.writeValueAsString(log))
                        .set(GoalEntity::getUpdateUser, userId)
                        .set(GoalEntity::getUpdateTime, LocalDateTime.now()));
        return current(owned(userId, id));
    }

    private Map<LocalDate, Integer> calendar(CalendarRange range) {
        return calendar
                .selectList(Wrappers.<WorkCalendarEntity>lambdaQuery()
                        .between(WorkCalendarEntity::getCalendarDate, range.start(), range.end()))
                .stream()
                .collect(Collectors.toMap(WorkCalendarEntity::getCalendarDate, WorkCalendarEntity::getDayType));
    }

    GoalVO calculate(GoalEntity source, LocalDate date, boolean details) {
        return calculate(source, date, details, null, new Calculation(null));
    }

    private GoalVO calculate(GoalEntity source, LocalDate date, boolean details, GoalVO view, Calculation calculation) {
        GoalEntity goal = details ? RecordApiConvertor.INSTANCE.copyGoal(source) : source;
        var today = calculation.today();
        var log = GoalCycleLog.read(json, goal);
        var since = details
                ? log.apply(goal, date)
                : log.revisions().isEmpty() ? null : log.revisions().getLast().until();
        var rule = GoalCycle.parse(json, goal);
        var period = rule.period(goal, date);
        var start =
                since != null && since.isAfter(period.start()) && !since.isAfter(period.end()) ? since : period.start();
        var end = period.end();
        if (view == null) {
            view = RecordApiConvertor.INSTANCE.toGoalVO(goal);
        }
        view.setPeriodStart(start.toString());
        view.setPeriodEnd(end.toString());
        view.setPeriodDays(details ? new ArrayList<>() : null);
        view.setCycleState(
                today.isBefore(start)
                        ? "future"
                        : today.isAfter(end) || goal.getStatus() == ProgressStatusEnum.COMPLETED
                                ? "ended"
                                : goal.getStatus() == ProgressStatusEnum.ON_HOLD ? "paused" : "active");
        Map<LocalDate, Integer> kinds = rule.calendarRequired()
                ? calculation.calendars().computeIfAbsent(new CalendarRange(start, end), this::calendar)
                : Map.of();
        var valid = start.datesUntil(end.plusDays(1))
                .filter(day -> period.scheduled() && !log.paused(day) && rule.includes(day, kinds.get(day)))
                .toList();
        view.setEligibleDays(valid.size());
        if (valid.isEmpty()) {
            if (!"paused".equals(view.getCycleState()) && !"future".equals(view.getCycleState())) {
                view.setCycleState("skipped");
            }
            return view;
        }
        if (today.isBefore(start)) {
            return view;
        }
        List<Map<LocalDate, BigDecimal>> values = new ArrayList<>();
        List<BigDecimal> totals = new ArrayList<>();
        List<String> names = new ArrayList<>();
        List<String> units = new ArrayList<>();
        var elapsed = valid.stream().filter(d -> !d.isAfter(today)).toList();
        var seen = new HashSet<StatisticQueryService.MeasureKey>();
        for (var c : rule.conditions()) {
            if (c.measure() == null) {
                names.add("手动记录");
                units.add("");
                values.add(log.entries());
                totals.add(elapsed.stream()
                        .map(d -> log.entries().getOrDefault(d, BigDecimal.ZERO))
                        .reduce(BigDecimal.ZERO, BigDecimal::add));
            } else {
                var result = statistics.period(
                        goal.getUserId(),
                        c.measure(),
                        start,
                        today.isBefore(end) ? today : end,
                        elapsed,
                        seen,
                        calculation.batch());
                names.add(result.label());
                units.add(result.unit());
                totals.add(result.value());
                values.add(result.days().stream()
                        .collect(Collectors.toMap(row -> LocalDate.parse(row.date()), StatisticDayVO::value)));
            }
        }
        view.setConditionNames(names);
        view.setConditionUnits(units);
        aggregate(view, rule, valid, values, totals, today);
        view.setProgressCheckedAt(LocalDateTime.now(GoalCycle.ZONE));
        return view;
    }

    static void aggregate(
            GoalVO view,
            GoalCycle rule,
            List<LocalDate> valid,
            List<Map<LocalDate, BigDecimal>> values,
            List<BigDecimal> totals,
            LocalDate today) {
        int passed = 0;
        for (var day : valid) {
            if (day.isAfter(today)) {
                break;
            }
            int matches = 0;
            List<BigDecimal> actual = new ArrayList<>();
            for (int i = 0; i < values.size(); i++) {
                var c = rule.conditions().get(i);
                var amount = values.get(i).getOrDefault(day, BigDecimal.ZERO);
                actual.add(amount);
                if (amount.compareTo(c.value()) >= 0) {
                    matches++;
                }
            }
            if (day.equals(today)) {
                view.setTodayValues(actual);
            }
            if (matches >= rule.required()) {
                passed++;
            }
            if (view.getPeriodDays() != null) {
                view.getPeriodDays().add(new GoalDayVO(day.toString(), actual, matches >= rule.required()));
            }
        }
        view.setPeriodValues(totals);
        view.setAchievedDays(passed);
        int satisfied = 0;
        for (int i = 0; i < totals.size(); i++) {
            if (totals.get(i).compareTo(rule.conditions().get(i).value()) >= 0) {
                satisfied++;
            }
        }
        view.setCurrentValue(
                switch (rule.mode()) {
                    case "days" -> BigDecimal.valueOf(passed);
                    case "rate" ->
                        BigDecimal.valueOf(100L * passed)
                                .divide(BigDecimal.valueOf(valid.size()), 2, RoundingMode.DOWN);
                    default -> totals.size() == 1 ? totals.getFirst() : BigDecimal.valueOf(satisfied);
                });
    }
}
