package top.aiolife.record.service;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;
import org.apache.ibatis.executor.statement.StatementHandler;
import org.apache.ibatis.plugin.Interceptor;
import org.apache.ibatis.plugin.Intercepts;
import org.apache.ibatis.plugin.Invocation;
import org.apache.ibatis.plugin.Signature;
import org.apache.ibatis.session.ResultHandler;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.ObjectMapper;
import top.aiolife.config.JsonConfig;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.record.mapper.UserThirdPartyAccountMapper;
import top.aiolife.record.pojo.entity.GoalEntity;
import top.aiolife.record.pojo.entity.UserDictDataEntity;
import top.aiolife.record.pojo.req.GoalConditionReq;
import top.aiolife.record.pojo.vo.GoalVO;
import top.aiolife.sso.mapper.UserMapper;
import top.aiolife.sso.mapper.UserSecondaryLockMenuMapper;
import top.aiolife.sso.service.SecondaryLockGuard;
import top.aiolife.sso.service.SecondaryLockMenuResolver;
import top.aiolife.statistics.mapper.StatisticAggregateMapper;
import top.aiolife.statistics.mapper.StatisticViewMapper;
import top.aiolife.statistics.pojo.req.StatisticFilterReq;
import top.aiolife.statistics.pojo.req.StatisticMeasureReq;
import top.aiolife.statistics.service.StatisticQueryService;
import top.aiolife.statistics.service.StatisticViewService;
import top.aiolife.support.PostgresFixture;
import top.aiolife.system.mapper.ISysMenuMapper;
import top.aiolife.system.mapper.IWorkCalendarMapper;
import top.aiolife.system.service.MenuAccessReader;
import top.aiolife.system.service.MenuVisualService;
import top.aiolife.system.service.impl.MenuServiceImpl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 对已加载的目标计数，使用隔离 PostgreSQL 中的真实视图、菜单和统计查询。 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class GoalBatchIntegrationTest {
    private static final long USER = 501L;
    private static final LocalDate MONDAY = LocalDate.of(2026, 6, 1);
    private static final StatisticMeasureReq TIME =
            new StatisticMeasureReq("time_activity", "duration", "sum", List.of());
    private final ObjectMapper json = JsonConfig.apiMapper();
    private final Queries queries = new Queries();
    private final UserDictDataService dictionaries = mock(UserDictDataService.class);
    private GoalCycleService cycles;
    private JdbcTemplate db;

    @Intercepts(
            @Signature(
                    type = StatementHandler.class,
                    method = "query",
                    args = {Statement.class, ResultHandler.class}))
    static class Queries implements Interceptor {
        int count;

        @Override
        public Object intercept(Invocation invocation) throws Throwable {
            count++;
            return invocation.proceed();
        }
    }

    @BeforeAll
    void setup() throws Exception {
        var source = PostgresFixture.create();
        db = new JdbcTemplate(source);
        db.execute(Files.readString(Path.of("sql/migrations/V20261110_02_006__menus.sql")));
        db.execute(Files.readString(Path.of("sql/migrations/V20261211_01__require_menu_account_bindings.sql")));
        db.execute("""
                INSERT INTO sys_user(id,username,nickname,role) VALUES(501,'goal-batch','目标测试','user');
                INSERT INTO time_record(id,user_id,date,start_minute,end_minute,duration_minutes) VALUES
                    (1,501,'2026-06-01',0,29,30),(2,501,'2026-06-02',0,39,40),(3,502,'2026-06-01',0,59,60);
                INSERT INTO user_dict_data(id,user_id,dict_type,dict_label,parent_id) VALUES
                    (100,501,'exercise_type','分组',NULL),(101,501,'exercise_type','项目',100);
                INSERT INTO exercise_record(id,user_id,exercise_date,exercise_type_id,exercise_count)
                    VALUES (1,501,'2026-06-01',101,8);
                INSERT INTO sys_work_calendar(calendar_date,day_type,source)
                    SELECT DATE '2026-06-01'+i,0,'fixture' FROM generate_series(0,6) i ON CONFLICT DO NOTHING
                """);
        var config = new MybatisConfiguration();
        for (var type : List.of(
                ISysMenuMapper.class,
                UserMapper.class,
                UserThirdPartyAccountMapper.class,
                UserSecondaryLockMenuMapper.class,
                StatisticViewMapper.class,
                StatisticAggregateMapper.class,
                IWorkCalendarMapper.class)) {
            config.addMapper(type);
        }
        config.addInterceptor(queries);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(source);
        factory.setConfiguration(config);
        var session = new SqlSessionTemplate(factory.getObject());
        var menuMapper = session.getMapper(ISysMenuMapper.class);
        var reader = new MenuAccessReader(menuMapper);
        var menus = new MenuServiceImpl(menuMapper, session.getMapper(UserThirdPartyAccountMapper.class), json, reader);
        var resolver = new SecondaryLockMenuResolver(session.getMapper(UserSecondaryLockMenuMapper.class), reader);
        var guard = new HomeSectionAccessGuard(
                new MenuVisualService(menus, session.getMapper(UserMapper.class)),
                new SecondaryLockGuard(resolver, mock(RedisUtil.class)));
        var statistics = new StatisticQueryService(
                new StatisticViewService(session.getMapper(StatisticViewMapper.class), json),
                session.getMapper(StatisticAggregateMapper.class),
                guard,
                null,
                dictionaries);
        cycles = new GoalCycleService(null, statistics, session.getMapper(IWorkCalendarMapper.class), json);
    }

    private GoalEntity weekly(String scope, List<LocalDate> excluded, GoalConditionReq... conditions) {
        var goal = new GoalEntity();
        goal.setUserId(USER);
        goal.setStartDate(MONDAY.atStartOfDay());
        goal.setEndDate(MONDAY.plusDays(6).atTime(23, 59));
        goal.setType(2);
        goal.setProgressMode("view");
        goal.setTargetOperator("gte");
        goal.setTargetValue(BigDecimal.ONE);
        goal.setCycleRule(json.writeValueAsString(
                new GoalCycle(1, scope, List.of(), excluded, "days", conditions.length, List.of(conditions))));
        return goal;
    }

    private GoalEntity single(StatisticMeasureReq measure) {
        var goal = weekly("all", List.of());
        goal.setCycleRule(null);
        goal.setViewMeasure(json.writeValueAsString(measure));
        return goal;
    }

    @Test
    void 五个双条件目标只读一次权限和视图且分别计算达标天数() {
        var count = new StatisticMeasureReq("time_activity", "records", "count", List.of());
        var goals = IntStream.rangeClosed(1, 5)
                .mapToObj(i -> weekly(
                        "all",
                        List.of(),
                        new GoalConditionReq(TIME, BigDecimal.valueOf(i * 10L)),
                        new GoalConditionReq(count, BigDecimal.ONE)))
                .toList();
        queries.count = 0;
        var result = cycles.currentAll(USER, goals);
        assertEquals(
                List.of(2, 2, 2, 1, 0),
                result.stream().map(GoalVO::getAchievedDays).toList());
        assertEquals(6, queries.count, "角色、菜单、锁、视图各一次，时迹聚合两次");
    }

    @Test
    void 筛选与日期范围和有效日分别隔离且等价数值共享() {
        var condition = new GoalConditionReq(TIME, BigDecimal.ONE);
        var monday = weekly("all", List.of(MONDAY.plusDays(1)), condition);
        var tuesday = weekly("all", List.of(MONDAY), condition);
        var shortRange = single(TIME);
        shortRange.setEndDate(MONDAY.atTime(23, 59));
        var filtered = List.of("35", "35.00").stream()
                .map(value -> single(new StatisticMeasureReq(
                        "time_activity", "duration", "sum", List.of(new StatisticFilterReq("duration", "gte", value)))))
                .toList();
        queries.count = 0;
        var result = cycles.currentAll(
                USER, List.of(monday, tuesday, single(TIME), shortRange, filtered.getFirst(), filtered.getLast()));
        assertEquals(30, result.getFirst().getPeriodValues().getFirst().intValueExact());
        assertEquals(40, result.get(1).getPeriodValues().getFirst().intValueExact());
        assertEquals(
                List.of(70, 30, 40, 40),
                result.stream()
                        .skip(2)
                        .map(r -> r.getCurrentValue().intValueExact())
                        .toList());
        assertEquals(9, queries.count);
    }

    @Test
    void 来源受限或下架只影响对应目标且下次请求重新鉴权() {
        var exercise = new StatisticMeasureReq("exercise_activity", "records", "count", List.of());
        var goals = List.of(single(TIME), single(exercise), single(TIME));
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getTokenValue).thenReturn("fixture-token");
            db.update("INSERT INTO user_secondary_lock_menu(id,user_id,menu_id) VALUES (1,501,1300)");
            var locked = cycles.currentAll(USER, goals);
            assertNull(locked.getFirst().getCurrentValue());
            assertTrue(locked.getLast().getProgressError().contains("解锁"));
            assertEquals(1, locked.get(1).getCurrentValue().intValueExact());
            db.update("DELETE FROM user_secondary_lock_menu WHERE id=1");
            db.update("UPDATE sys_menu SET roles='admin' WHERE id=1300");
            assertNull(cycles.currentAll(USER, goals).getFirst().getCurrentValue());
            db.update("UPDATE sys_menu SET roles=NULL WHERE id=1300");
            db.update("UPDATE statistic_view SET enabled=0 WHERE code='exercise_activity'");
            var refreshed = cycles.currentAll(USER, goals);
            assertEquals(70, refreshed.getFirst().getCurrentValue().intValueExact());
            assertTrue(refreshed.get(1).getProgressError().contains("下架"));
        } finally {
            db.update("DELETE FROM user_secondary_lock_menu WHERE id=1");
            db.update("UPDATE sys_menu SET roles=NULL WHERE id=1300");
            db.update("UPDATE statistic_view SET enabled=1 WHERE code='exercise_activity'");
        }
    }

    @Test
    void 日历与运动项目只读一次且单个目标内仍禁止重复指标() {
        var item = new UserDictDataEntity();
        item.setId(101L);
        item.setParentId(100L);
        when(dictionaries.listUserVisibleDictData(USER, "exercise_type", true)).thenReturn(List.of(item));
        var measure = new StatisticMeasureReq(
                "exercise_activity", "quantity", "sum", List.of(new StatisticFilterReq("exerciseType", "eq", "101")));
        var condition = new GoalConditionReq(measure, BigDecimal.ONE);
        var duplicate = new GoalConditionReq(
                new StatisticMeasureReq(
                        "exercise_activity",
                        "quantity",
                        "sum",
                        List.of(measure.filters().getFirst(), measure.filters().getFirst())),
                BigDecimal.TEN);
        queries.count = 0;
        var result = cycles.currentAll(
                USER,
                List.of(
                        weekly("work", List.of(), condition),
                        weekly("work", List.of(), condition, duplicate),
                        weekly("work", List.of(), condition)));
        assertEquals(8, result.getFirst().getPeriodValues().getFirst().intValueExact());
        assertTrue(result.get(1).getProgressError().contains("重复"));
        assertEquals(1, result.getLast().getAchievedDays());
        assertEquals(6, queries.count);
        verify(dictionaries).listUserVisibleDictData(USER, "exercise_type", true);
    }

    @Test
    void 手动和自定义查询目标无需读取统计配置且拒绝混入其他用户() {
        var manual = new GoalEntity();
        manual.setUserId(USER);
        manual.setProgressMode("manual");
        var graphql = new GoalEntity();
        graphql.setUserId(USER);
        graphql.setProgressMode("graphql");
        graphql.setCurrentValue(BigDecimal.TEN);
        queries.count = 0;
        assertEquals(
                BigDecimal.TEN,
                cycles.currentAll(USER, List.of(manual, graphql)).getLast().getCurrentValue());
        assertThrows(IllegalArgumentException.class, () -> cycles.currentAll(USER + 1, List.of(manual)));
        assertEquals(0, queries.count);
    }
}
