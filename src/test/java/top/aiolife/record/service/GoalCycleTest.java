package top.aiolife.record.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import top.aiolife.config.JsonConfig;
import top.aiolife.record.pojo.entity.GoalEntity;
import top.aiolife.record.pojo.req.GoalConditionReq;
import top.aiolife.record.pojo.vo.GoalVO;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GoalCycleTest {
    private final ObjectMapper json = JsonConfig.apiMapper();
    private final LocalDate first = LocalDate.of(2026, 12, 23);

    private GoalCycle cycle(int interval, String scope, List<Integer> dates) {
        return new GoalCycle(
                interval,
                scope,
                dates,
                List.of(),
                "rate",
                1,
                List.of(new GoalConditionReq(null, BigDecimal.valueOf(30))));
    }

    private GoalEntity goal(int type) {
        GoalEntity entity = new GoalEntity();
        entity.setType(type);
        entity.setStartDate(first.atStartOfDay());
        entity.setProgressMode("manual");
        entity.setTargetValue(BigDecimal.valueOf(90));
        entity.setTargetOperator("gte");
        return entity;
    }

    @Test
    void 自选周三生效截断首期_周一开新一周_每双周跨年() {
        var week = goal(2);
        var single = cycle(1, "all", List.of());
        assertEquals(new GoalCycle.Period(first, first.plusDays(4), true), single.period(week, first));
        var monday = first.plusDays(5);
        assertEquals(new GoalCycle.Period(monday, monday.plusDays(6), true), single.period(week, monday));
        var pair = cycle(2, "all", List.of());
        assertEquals(LocalDate.of(2027, 1, 3), pair.period(week, monday).end());
        assertEquals(
                LocalDate.of(2027, 1, 4),
                pair.period(week, LocalDate.of(2027, 1, 6)).start());
    }

    @Test
    void 按日间隔与指定日期_调休分类不按星期猜测() {
        var rule = cycle(2, "weekdays", List.of(3, 5));
        assertTrue(rule.period(goal(1), first).scheduled());
        assertFalse(rule.period(goal(1), first.plusDays(1)).scheduled());
        assertTrue(rule.includes(first.plusDays(2), null));
        assertFalse(rule.includes(first.plusDays(4), null));
        for (int day = 0; day < 4; day++) {
            assertEquals(day == 0 || day == 3, cycle(1, "work", List.of()).includes(first, day));
            assertEquals(day == 1 || day == 2, cycle(1, "rest", List.of()).includes(first, day));
            assertEquals(day == 2, cycle(1, "holiday", List.of()).includes(first, day));
        }
        assertThrows(
                IllegalArgumentException.class,
                () -> cycle(1, "work", List.of()).includes(first, null));
    }

    @Test
    void 每三个月和闰月最后一天_排除日优先() {
        var rule = cycle(3, "monthdays", List.of(32));
        var end = LocalDate.of(2028, 2, 29);
        assertEquals(end, rule.period(goal(3), end.minusDays(2)).end());
        assertTrue(rule.includes(end, null));
        assertFalse(rule.includes(end.minusDays(1), null));
        var skip = new GoalCycle(1, "work", List.of(), List.of(first), "total", 1, List.of());
        assertFalse(skip.includes(first, null));
    }

    @Test
    void 比例按有效日期总数_不把未到日期或无记录日期计为达标() {
        var rule = cycle(1, "all", List.of());
        var view = new GoalVO();
        var days = first.datesUntil(first.plusDays(3)).toList();
        var values = Map.of(first, BigDecimal.valueOf(30), first.plusDays(2), BigDecimal.valueOf(60));
        GoalCycleService.aggregate(
                view, rule, days, List.of(values), List.of(BigDecimal.valueOf(30)), first.plusDays(1));
        assertEquals(new BigDecimal("33.33"), view.getCurrentValue());
        assertEquals(1, view.getAchievedDays());
        GoalCycleService.aggregate(
                view, rule, days, List.of(values), List.of(BigDecimal.valueOf(90)), first.plusDays(2));
        assertEquals(new BigDecimal("66.66"), view.getCurrentValue());
        assertEquals(2, view.getAchievedDays());
    }

    @Test
    void 禁止自动记录直接覆盖进度_拒绝非法目标条件() {
        var row = goal(2);
        row.setCycleRule(json.writeValueAsString(cycle(1, "all", List.of())));
        row.setProgressMode("view");
        assertThrows(IllegalArgumentException.class, () -> GoalCycle.parse(json, row));
        row.setProgressMode("manual");
        row.setTargetValue(BigDecimal.valueOf(101));
        assertThrows(IllegalArgumentException.class, () -> GoalCycle.parse(json, row));
        row.setTargetValue(BigDecimal.TEN);
        row.setCurrentValue(BigDecimal.TEN);
        assertThrows(IllegalArgumentException.class, () -> new GoalProgressEvaluator(json, null).validate(row));
    }
}
