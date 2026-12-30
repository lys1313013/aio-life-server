package top.aiolife.record.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import top.aiolife.core.exception.SecondaryLockRequiredException;
import top.aiolife.record.pojo.enums.ProgressStatusEnum;
import top.aiolife.record.pojo.req.GoalConditionReq;
import top.aiolife.record.pojo.req.GoalCreateReq;
import top.aiolife.record.pojo.req.GoalCycleReq;
import top.aiolife.record.pojo.req.GoalEntryReq;
import top.aiolife.record.pojo.req.GoalProgressPreviewReq;
import top.aiolife.record.pojo.req.GoalUpdateReq;
import top.aiolife.record.service.GoalCycle;
import top.aiolife.statistics.pojo.req.StatisticDefinitionReq;
import top.aiolife.statistics.pojo.req.StatisticFieldReq;
import top.aiolife.statistics.pojo.req.StatisticFilterReq;
import top.aiolife.statistics.pojo.req.StatisticMeasureReq;
import top.aiolife.statistics.pojo.req.StatisticQueryReq;
import top.aiolife.statistics.service.StatisticQueryService;
import top.aiolife.statistics.service.StatisticViewService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 仅在隔离 PostgreSQL 上使用虚构记录，结束后整笔回滚。 */
class StatisticGoalIntegrationTest extends BaseIntegrationTest {
    private static final long USER = 87650601L;
    private static final String UID = Long.toString(USER);
    private static final LocalDate MONDAY = LocalDate.of(2026, 6, 1);

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    GoalController goals;

    @Autowired
    StatisticViewService views;

    @Autowired
    StatisticQueryService queries;

    @BeforeEach
    void fixture() {
        jdbc.update("INSERT INTO sys_user (id,username,nickname) VALUES (?, 'goal-fixture','模拟用户')", USER);
        jdbc.execute("""
            INSERT INTO user_dict_data (id, user_id, dict_type, dict_label, parent_id)
              VALUES (9007199254740993122,87650601,'exercise_type','分组',NULL),
                     (9007199254740993123,87650601,'exercise_type','模拟运动',9007199254740993122);
            INSERT INTO time_record(id,user_id,date,start_minute,end_minute,duration_minutes)
              VALUES(87650601,87650601,'2026-06-01',10,39,30),
                    (87650602,87650602,'2026-06-02',10,109,100);
            INSERT INTO exercise_record(id,user_id,exercise_date,exercise_type_id,exercise_count,time_record_id,is_deleted) VALUES
              (87650601,87650601,'2026-06-01',9007199254740993123,20,87650601,0),
              (87650602,87650601,'2026-06-01',9007199254740993123,30,87650601,0),
              (87650603,87650601,'2026-06-02',9007199254740993123,60,87650602,0),
              (87650604,87650601,'2026-06-03',9007199254740993123,90,NULL,1),
              (87650605,87650602,'2026-06-02',9007199254740993123,90,NULL,0),
              (87650606,87650601,'2026-06-06',9007199254740993123,80,NULL,0),
              (87650607,87650601,'2026-06-07',NULL,20,NULL,0);
            """);
    }

    private StatisticMeasureReq quantity(String function) {
        return new StatisticMeasureReq(
                "exercise_activity",
                "quantity",
                function,
                List.of(new StatisticFilterReq("exerciseType", "eq", "9007199254740993123")));
    }

    private StatisticQueryReq query(StatisticMeasureReq measure) {
        return new StatisticQueryReq(measure, MONDAY, MONDAY.plusDays(6), "day", null);
    }

    private GoalCreateReq goal(String progress, String mode, int target, GoalConditionReq... conditions) {
        var goal = new GoalCreateReq();
        goal.setTitle("虚构周期");
        goal.setType(2);
        goal.setStatus(ProgressStatusEnum.IN_PROGRESS);
        goal.setStartDate(MONDAY.atStartOfDay());
        goal.setEndDate(MONDAY.plusDays(6).atTime(23, 59, 59));
        goal.setProgressMode(progress);
        goal.setTargetValue(BigDecimal.valueOf(target));
        goal.setCycleRule(
                new GoalCycleReq(1, "all", List.of(), List.of(), mode, conditions.length, List.of(conditions)));
        return goal;
    }

    @Test
    void 发布多表视图_草稿不可见_按用户隔离_关联不重复_失效后拒绝查询() {
        var definition = new StatisticDefinitionReq(
                "my_exercise",
                "模拟视图",
                "exercise_record",
                "exerciseDate",
                List.of("exerciseType", "time"),
                List.of(
                        new StatisticFieldReq("exerciseType", "运动类型", "", true, List.of()),
                        new StatisticFieldReq("sessions", "次数", "次", false, List.of("distinct")),
                        new StatisticFieldReq("duration", "最长时长", "分钟", true, List.of("max"))),
                List.of());
        var saved = views.create(USER, definition);
        var measure = new StatisticMeasureReq(
                definition.code(), "duration", "max", quantity("sum").filters());
        assertFalse(saved.published());
        assertThrows(IllegalArgumentException.class, () -> queries.query(USER, query(measure)));
        var preview = queries.preview(USER, definition, query(measure));
        assertEquals(new BigDecimal("30.00"), preview.value());
        var live = views.enable(USER, saved.id(), 1, true);
        assertTrue(live.published());
        assertThrows(IllegalArgumentException.class, () -> views.enable(USER, saved.id(), 1, false));
        assertEquals(preview, queries.query(USER, query(measure)));
        var sessions = new StatisticMeasureReq(definition.code(), "sessions", "distinct", List.of());
        assertEquals(1, queries.query(USER, query(sessions)).value().intValueExact());
        var forbidden = new StatisticMeasureReq(definition.code(), "duration", "sum", List.of());
        assertThrows(IllegalArgumentException.class, () -> queries.query(USER, query(forbidden)));
        var draft = views.save(
                USER,
                saved.id(),
                2,
                new StatisticDefinitionReq(
                        definition.code(),
                        "新标题",
                        definition.source(),
                        definition.dateField(),
                        definition.relations(),
                        definition.fields(),
                        List.of()));
        assertTrue(draft.changed());
        assertEquals("模拟视图", queries.describe(USER, definition.code()).name());
        views.enable(USER, saved.id(), draft.revision(), false);
        assertThrows(IllegalArgumentException.class, () -> queries.query(USER, query(measure)));
    }

    @Test
    void 实际按日聚合并排除其他用户和已删除数据_整期平均按原始记录计算() {
        var result = queries.query(USER, query(quantity("sum")));
        assertEquals(3, result.days().size());
        assertEquals(190, result.value().intValueExact());
        assertEquals(50, result.days().getFirst().value().intValueExact());
        assertEquals(
                new BigDecimal("47.50"),
                queries.query(USER, query(quantity("avg"))).value());
        var count = queries.query(
                USER,
                new StatisticQueryReq(quantity("sum"), MONDAY, MONDAY.plusDays(5), "day", BigDecimal.valueOf(60)));
        assertEquals(2, count.value().intValueExact());
        assertTrue(queries.options(USER, "exercise_activity", "exerciseType").stream()
                .anyMatch(option -> option.code().equals("9007199254740993123")));
        for (var view : queries.list(USER)) {
            for (var field : view.fields()) {
                for (var fn : field.functions()) {
                    var measure = "exercise_activity".equals(view.code()) && "quantity".equals(field.code())
                            ? quantity(fn)
                            : new StatisticMeasureReq(view.code(), field.code(), fn, List.of());
                    queries.query(USER, query(measure));
                }
            }
        }
    }

    @Test
    void 阅读时长_先筛单次时长再按日累计_累计达标与单次达标分别计数() {
        jdbc.update("INSERT INTO time_tracker_category(id,user_id,name) VALUES (87650888,?,'阅读')", USER);
        // 周一 25 + 15，周二 10 + 20，周三 30。另有他人、已删除、跨周和夹具中的无分类记录。
        jdbc.update("""
                INSERT INTO time_record(id,user_id,date,category_id,start_minute,end_minute,duration_minutes,is_deleted)
                VALUES (87651001,87650601,'2026-06-01',87650888,480,504,25,0),
                       (87651002,87650601,'2026-06-01',87650888,600,614,15,0),
                       (87651003,87650601,'2026-06-02',87650888,480,489,10,0),
                       (87651004,87650601,'2026-06-02',87650888,600,619,20,0),
                       (87651005,87650601,'2026-06-03',87650888,480,509,30,0),
                       (87651006,87650602,'2026-06-04',87650888,480,539,60,0),
                       (87651007,87650601,'2026-06-05',87650888,480,539,60,1),
                       (87651008,87650601,'2026-06-08',87650888,480,539,60,0)
                """);
        var reading = new StatisticFilterReq("category", "eq", "87650888");
        var total = new StatisticMeasureReq("time_activity", "duration", "sum", List.of(reading));
        var single = new StatisticMeasureReq("time_activity", "duration", "max", List.of(reading));
        var eligible = new StatisticMeasureReq(
                "time_activity", "duration", "sum", List.of(reading, new StatisticFilterReq("duration", "gte", "20")));

        assertEquals(100, queries.query(USER, query(total)).value().intValueExact());
        var filtered = queries.query(USER, query(eligible));
        assertEquals(
                List.of(25, 20, 30),
                filtered.days().stream().map(day -> day.value().intValueExact()).toList());
        assertEquals(3, qualifyingDays(total));
        assertEquals(1, qualifyingDays(single));
        assertEquals(1, qualifyingDays(eligible));
    }

    private int qualifyingDays(StatisticMeasureReq measure) {
        var daily = new StatisticQueryReq(measure, MONDAY, MONDAY.plusDays(6), "day", BigDecimal.valueOf(30));
        return queries.query(USER, daily).value().intValueExact();
    }

    @Test
    void 运动数量限制单个二级项目_整组仍可统计记录数和天数() {
        jdbc.update(
                "INSERT INTO user_dict_data (id,user_id,dict_type,dict_label,parent_id,extra_data) "
                        + "VALUES (9007199254740993124,87650601,'exercise_type','计时运动',9007199254740993122,?::jsonb)",
                "{\"measureInMinutes\":true}");
        jdbc.update("INSERT INTO exercise_record(id,user_id,exercise_date,exercise_type_id,exercise_count) "
                + "VALUES (87650608,87650601,'2026-06-01',9007199254740993124,5)");
        var group = new StatisticFilterReq("exerciseType", "eq", "9007199254740993122");
        var exclude = new StatisticFilterReq("exerciseType", "ne", "9007199254740993122");
        var records = new StatisticMeasureReq("exercise_activity", "records", "count", List.of(group));
        var days = new StatisticMeasureReq("exercise_activity", "days", "distinct", List.of(group));
        assertEquals(5, queries.query(USER, query(records)).value().intValueExact());
        assertEquals(3, queries.query(USER, query(days)).value().intValueExact());
        assertEquals(
                0,
                queries.query(
                                USER,
                                query(new StatisticMeasureReq(
                                        "exercise_activity", "records", "count", List.of(exclude))))
                        .value()
                        .intValueExact());
        for (String fn : List.of("sum", "avg")) {
            for (var filters : List.of(
                    List.<StatisticFilterReq>of(),
                    List.of(group),
                    List.of(exclude),
                    List.of(new StatisticFilterReq("exerciseType", "eq", "999999999")))) {
                var invalid = new StatisticMeasureReq("exercise_activity", "quantity", fn, filters);
                assertThrows(IllegalArgumentException.class, () -> queries.query(USER, query(invalid)));
                assertThrows(
                        IllegalArgumentException.class,
                        () -> goals.createGoal(
                                UID, goal("view", "total", 20, new GoalConditionReq(invalid, BigDecimal.TEN))));
            }
        }
        jdbc.update("UPDATE user_dict_data SET is_enabled=0 WHERE id=9007199254740993123");
        assertEquals(190, queries.query(USER, query(quantity("sum"))).value().intValueExact());
        assertTrue(queries.options(USER, "exercise_activity", "exerciseType").stream()
                .anyMatch(option -> option.name().equals("分组 / 模拟运动")));
    }

    @Test
    void 编辑预览保留暂停及手动记录_不落库_切换周期后与保存一致() {
        var draft = goal("manual", "days", 2, new GoalConditionReq(null, BigDecimal.TEN));
        var saved = assertSuccessWithData(goals.createGoal(UID, draft));
        var id = saved.getId().toString();
        jdbc.update("""
                UPDATE goal SET cycle_log='{"entries":{"2026-06-01":10},
                  "pauses":[{"start":"2026-06-02","resume":"2026-06-03"}],"revisions":[]}'::jsonb WHERE id=?
                """, saved.getId());
        String sql = "SELECT cycle_log::text FROM goal WHERE id=?";
        String original = jdbc.queryForObject(sql, String.class, saved.getId());
        assertEquals(7, assertSuccessWithData(goals.previewPeriod(UID, draft)).getEligibleDays());
        assertThrows(IllegalArgumentException.class, () -> goals.previewEditedPeriod("87650602", id, draft));
        draft.setType(3);
        var preview = assertSuccessWithData(goals.previewEditedPeriod(UID, id, draft));
        assertEquals(6, preview.getEligibleDays());
        assertEquals(1, preview.getAchievedDays());
        assertEquals(original, jdbc.queryForObject(sql, String.class, saved.getId()));
        var patch = new GoalUpdateReq();
        patch.setId(saved.getId());
        patch.setType(3);
        var updated = assertSuccessWithData(goals.updateGoal(UID, patch));
        assertEquals(preview.getEligibleDays(), updated.getEligibleDays());
        assertEquals(preview.getCurrentValue(), updated.getCurrentValue());
        assertEquals(preview.getPeriodStart(), updated.getPeriodStart());
    }

    @Test
    void 同一指标忽略筛选顺序重复条件与数值尾零() {
        var lower = new StatisticFilterReq("amount", "gte", "2");
        var upper = new StatisticFilterReq("amount", "lte", "12");
        var first = new StatisticMeasureReq("expense_flow", "amount", "avg", List.of(lower, upper));
        for (var min : List.of("2", "2.00", "3")) {
            var second = new StatisticMeasureReq(
                    "expense_flow",
                    "amount",
                    "avg",
                    List.of(upper, new StatisticFilterReq("amount", "gte", min), upper));
            var draft = goal(
                    "view",
                    "days",
                    1,
                    new GoalConditionReq(first, BigDecimal.ONE),
                    new GoalConditionReq(second, BigDecimal.TEN));
            if (min.equals("3")) {
                assertSuccess(goals.previewPeriod(UID, draft));
                assertSuccess(goals.createGoal(UID, draft));
            } else {
                assertEquals(
                        "请勿重复添加同一指标",
                        assertThrows(IllegalArgumentException.class, () -> goals.previewPeriod(UID, draft))
                                .getMessage());
                assertThrows(IllegalArgumentException.class, () -> goals.createGoal(UID, draft));
            }
        }
    }

    @Test
    void 平均值按原始精度判定每日周期和一次性目标() {
        jdbc.update("""
                INSERT INTO expense(id,user_id,expense_type_id,pay_type_id,expense_date,bookkeeping_amount) VALUES
                (87650601,87650601,1,1,'2026-06-01',9.99),(87650602,87650601,1,1,'2026-06-01',10),
                (87650603,87650601,1,1,'2026-06-02',10),
                (87650604,87650601,1,1,'2026-06-03',10.02),(87650605,87650601,1,1,'2026-06-03',10),
                (87650606,87650601,1,1,'2026-06-03',10),(87650607,87650601,1,1,'2026-06-03',10),
                (87650608,87650601,1,1,'2026-06-03',10)
                """);
        var average = new StatisticMeasureReq("expense_flow", "amount", "avg", List.of());
        var daily =
                queries.query(USER, new StatisticQueryReq(average, MONDAY, MONDAY.plusDays(2), "day", BigDecimal.TEN));
        assertEquals(2, daily.value().intValueExact());
        assertEquals(new BigDecimal("9.995"), daily.days().getFirst().value());
        var cycle = goal("view", "days", 2, new GoalConditionReq(average, BigDecimal.TEN));
        assertEquals(2, assertSuccessWithData(goals.previewPeriod(UID, cycle)).getAchievedDays());
        var input = new GoalProgressPreviewReq();
        input.setProgressMode("view");
        input.setViewMeasure(average);
        input.setTargetValue(BigDecimal.TEN);
        for (int day = 0; day < 3; day++) {
            input.setStartDate(MONDAY.plusDays(day).atStartOfDay());
            input.setEndDate(MONDAY.plusDays(day).atTime(23, 59, 59));
            input.setTargetOperator("gte");
            assertEquals(
                    day >= 1,
                    assertSuccessWithData(goals.previewProgress(UID, "fixture", input))
                            .isAchieved());
            input.setTargetOperator("gt");
            assertEquals(
                    day == 2,
                    assertSuccessWithData(goals.previewProgress(UID, "fixture", input))
                            .isAchieved());
        }
    }

    @Test
    void 多条件按同一天判断_年内补录重算_来源锁定不返回成绩() {
        var create = goal(
                "view",
                "days",
                2,
                new GoalConditionReq(quantity("sum"), BigDecimal.valueOf(50)),
                new GoalConditionReq(
                        new StatisticMeasureReq("time_activity", "duration", "sum", List.of()),
                        BigDecimal.valueOf(30)));
        assertEquals(
                1,
                assertSuccessWithData(goals.previewPeriod(UID, create))
                        .getCurrentValue()
                        .intValueExact());
        var row = assertSuccessWithData(goals.createGoal(UID, create));
        String id = row.getId().toString();
        assertEquals(1, row.getCurrentValue().intValueExact());
        assertEquals(7, row.getEligibleDays());
        assertEquals(2, row.getCycleRule().conditions().size());
        jdbc.update(
                "INSERT INTO time_record(id,user_id,date,start_minute,end_minute,duration_minutes) VALUES(87650603,87650601,'2026-06-02',50,79,30)");
        var history = assertSuccessWithData(goals.period(UID, id, MONDAY.toString()));
        assertEquals(2, history.getCurrentValue().intValueExact());
        assertEquals(7, history.getPeriodDays().size());
        assertThrows(IllegalArgumentException.class, () -> goals.period("87650602", id, MONDAY.toString()));
        jdbc.update("INSERT INTO user_secondary_lock_menu(id,user_id,menu_id) VALUES(87650601,?,1301)", USER);
        assertThrows(SecondaryLockRequiredException.class, () -> goals.period(UID, id, MONDAY.toString()));
        var locked = assertSuccessWithData(goals.queryGoals(UID, null, null, null, null))
                .getFirst();
        assertNull(locked.getCurrentValue());
        assertTrue(locked.getProgressError().contains("解锁"));
    }

    @Test
    void 手动目标按日替换记录_只修改标题保留规则_不接受无效日期() {
        var create = goal("manual", "rate", 90, new GoalConditionReq(null, BigDecimal.TEN));
        create.setCycleRule(new GoalCycleReq(
                1,
                "weekdays",
                List.of(1, 2, 3),
                List.of(MONDAY.plusDays(2)),
                "rate",
                1,
                create.getCycleRule().conditions()));
        var row = assertSuccessWithData(goals.createGoal(UID, create));
        var id = row.getId().toString();
        var entry = new GoalEntryReq();
        entry.setDate(MONDAY);
        entry.setValue(BigDecimal.TEN);
        for (int i = 0; i < 2; i++) {
            assertEquals(
                    50,
                    assertSuccessWithData(goals.entry(UID, id, entry))
                            .getCurrentValue()
                            .intValueExact());
        }
        var update = new GoalUpdateReq();
        update.setId(row.getId());
        update.setTitle("新的标题");
        assertEquals(
                50,
                assertSuccessWithData(goals.updateGoal(UID, update))
                        .getCurrentValue()
                        .intValueExact());
        entry.setDate(MONDAY.plusDays(2));
        assertThrows(IllegalArgumentException.class, () -> goals.entry(UID, id, entry));
    }

    @Test
    void 改规则仅影响本期及以后_历史按原规则重算_补录互不覆盖() {
        var create = goal("manual", "days", 2, new GoalConditionReq(null, BigDecimal.TEN));
        var today = LocalDate.now(GoalCycle.ZONE);
        var oldDay = today.minusWeeks(2);
        create.setStartDate(oldDay.minusWeeks(1).atStartOfDay());
        create.setEndDate(null);
        var saved = assertSuccessWithData(goals.createGoal(UID, create));
        String id = saved.getId().toString();
        var entry = new GoalEntryReq();
        entry.setDate(oldDay);
        entry.setValue(BigDecimal.TEN);
        goals.entry(UID, id, entry);
        var change = new GoalUpdateReq();
        change.setId(saved.getId());
        change.setCycleRule(new GoalCycleReq(
                1,
                "all",
                List.of(),
                List.of(),
                "days",
                1,
                List.of(new GoalConditionReq(null, BigDecimal.valueOf(20)))));
        goals.updateGoal(UID, change);
        entry.setDate(today);
        goals.entry(UID, id, entry);
        var before = assertSuccessWithData(goals.period(UID, id, oldDay.toString()));
        var after = assertSuccessWithData(goals.period(UID, id, today.toString()));
        assertEquals(1, before.getAchievedDays());
        assertEquals(0, after.getAchievedDays());
        assertEquals(10, after.getTodayValues().getFirst().intValueExact());
        assertEquals(10, before.getCycleRule().conditions().getFirst().value().intValueExact());
        assertEquals(20, after.getCycleRule().conditions().getFirst().value().intValueExact());
        entry.setDate(oldDay);
        entry.setValue(BigDecimal.ONE);
        goals.entry(UID, id, entry);
        assertEquals(
                0,
                assertSuccessWithData(goals.period(UID, id, oldDay.toString())).getAchievedDays());
        assertEquals(
                10,
                assertSuccessWithData(goals.period(UID, id, today.toString()))
                        .getTodayValues()
                        .getFirst()
                        .intValueExact());
    }

    @Test
    void 工作日统计包含补班排除放假_缺失日历和下架分别反馈() {
        jdbc.update("UPDATE sys_work_calendar SET day_type=2 WHERE calendar_date=?", MONDAY.plusDays(1));
        jdbc.update("UPDATE sys_work_calendar SET day_type=3 WHERE calendar_date=?", MONDAY.plusDays(5));
        var create = goal("view", "total", 100, new GoalConditionReq(quantity("sum"), BigDecimal.valueOf(100)));
        create.setCycleRule(new GoalCycleReq(
                1,
                "work",
                List.of(),
                List.of(),
                "total",
                1,
                create.getCycleRule().conditions()));
        var row = assertSuccessWithData(goals.createGoal(UID, create));
        assertEquals(130, row.getCurrentValue().intValueExact());
        assertEquals(5, row.getEligibleDays());
        assertEquals("个", row.getConditionUnits().getFirst());
        jdbc.update("DELETE FROM sys_work_calendar WHERE calendar_date=?", MONDAY);
        var missing = assertSuccessWithData(goals.queryGoals(UID, null, null, null, null))
                .getFirst();
        assertTrue(missing.getProgressError().contains("工作日历缺失"));
        assertNull(missing.getCurrentValue());
        create.setCycleRule(new GoalCycleReq(
                1,
                "all",
                List.of(),
                List.of(),
                "total",
                1,
                create.getCycleRule().conditions()));
        var second = assertSuccessWithData(goals.createGoal(UID, create));
        jdbc.update("UPDATE statistic_view SET enabled=0 WHERE code='exercise_activity'");
        var disabled = assertSuccessWithData(goals.queryGoals(UID, null, null, null, null)).stream()
                .filter(g -> g.getId().equals(second.getId()))
                .findFirst()
                .orElseThrow();
        assertTrue(disabled.getProgressError().contains("下架"));
        assertNull(disabled.getCurrentValue());
    }

    @Test
    void 非周期年度目标直接选择统计视图_按日去重_严格超过并保留原起止日期() {
        long id = 87650888L;
        jdbc.update("""
                INSERT INTO goal(id,user_id,type,title,start_date,end_date,target_value,target_operator,
                    progress_mode,progress_query,progress_value_path,current_value)
                VALUES(?, ?, 6,'模拟年度记录','2026-01-01','2026-12-31 23:59:59',60,'gt','graphql','query { original }','original',5)
                """, id, USER);
        jdbc.update("INSERT INTO time_tracker_category(id,user_id,name) VALUES(?,?,?)", id, USER, "测试分类");
        jdbc.update("""
                INSERT INTO time_record(id,user_id,date,category_id,start_minute,end_minute,duration_minutes)
                SELECT 87651000 + i, ?, DATE '2026-01-01' + i, ?, 0, 2, 3 FROM generate_series(0,59) AS i
                """, USER, id);
        jdbc.update("""
                INSERT INTO time_record(id,user_id,date,category_id,start_minute,end_minute,duration_minutes) VALUES
                  (87652001,?, '2026-01-01',?,0,3,4),(87652002,?, '2026-03-10',?,0,0,1),
                  (87652003,?, '2026-03-11',?,1,3,3),(87652004,?, '2025-12-31',?,0,3,4)
                """, USER, id, USER, id, USER, id, USER, id);
        var measure = new StatisticMeasureReq(
                "time_activity",
                "days",
                "distinct",
                List.of(
                        new StatisticFilterReq("startMinute", "eq", "0"),
                        new StatisticFilterReq("endMinute", "gte", "1"),
                        new StatisticFilterReq("category", "eq", Long.toString(id))));
        var input = new GoalProgressPreviewReq();
        input.setProgressMode("view");
        input.setViewMeasure(measure);
        input.setStartDate(LocalDate.of(2026, 1, 1).atStartOfDay());
        input.setEndDate(LocalDate.of(2026, 12, 31).atTime(23, 59, 59));
        input.setTargetOperator("gt");
        input.setTargetValue(BigDecimal.valueOf(60));
        var preview = assertSuccessWithData(goals.previewProgress(UID, "fixture", input));
        assertEquals(60, preview.getCurrentValue().intValueExact());
        assertEquals(99, preview.getProgressPercent());
        assertFalse(preview.isAchieved());
        assertEquals("graphql", jdbc.queryForObject("SELECT progress_mode FROM goal WHERE id=?", String.class, id));
        var change = new GoalUpdateReq();
        change.setId(id);
        change.setProgressMode("view");
        change.setViewMeasure(measure);
        var saved = assertSuccessWithData(goals.updateGoal(UID, change));
        assertNull(saved.getProgressQuery());
        assertNull(saved.getCycleRule());
        assertEquals("gt", saved.getTargetOperator());
        assertEquals(input.getStartDate(), saved.getStartDate());
        assertEquals(input.getEndDate(), saved.getEndDate());
        assertEquals("time_activity", saved.getViewMeasure().view());
        assertEquals(60, saved.getCurrentValue().intValueExact());
        jdbc.update(
                "INSERT INTO time_record(id,user_id,date,category_id,start_minute,end_minute,duration_minutes) VALUES(87652999,?,'2026-03-12',?,0,1,2)",
                USER,
                id);
        var completed = assertSuccessWithData(goals.previewProgress(UID, "fixture", input));
        assertTrue(completed.isAchieved());
        assertEquals(100, completed.getProgressPercent());
        var rename = new GoalUpdateReq();
        rename.setId(id);
        rename.setTitle("只更新标题");
        assertEquals(
                61,
                assertSuccessWithData(goals.updateGoal(UID, rename))
                        .getCurrentValue()
                        .intValueExact());
        var manual = new GoalUpdateReq();
        manual.setId(id);
        manual.setProgressMode("manual");
        manual.setCurrentValue(BigDecimal.TEN);
        var updated = assertSuccessWithData(goals.updateGoal(UID, manual));
        assertNull(updated.getViewMeasure());
        assertEquals(10, updated.getCurrentValue().intValueExact());
    }
}
