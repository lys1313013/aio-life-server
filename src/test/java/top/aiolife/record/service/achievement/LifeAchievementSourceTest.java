package top.aiolife.record.service.achievement;

import tools.jackson.databind.json.JsonMapper;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import top.aiolife.record.mapper.IGoalMapper;
import top.aiolife.record.mapper.LifeAchievementMapper;
import top.aiolife.record.pojo.entity.GoalEntity;
import top.aiolife.record.pojo.req.GoalUpdateReq;
import top.aiolife.record.pojo.enums.ProgressStatusEnum;
import top.aiolife.record.service.GoalProgressEvaluator;
import top.aiolife.record.service.impl.GoalServiceImpl;
import top.aiolife.support.CurrentSchema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 在独立 PostgreSQL 18 上执行现行 DDL、真实 Mapper 和整组生活成就回算。 */
@Tag("integration")
class LifeAchievementSourceTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);
    private static final GenericContainer<?> POSTGRES = new GenericContainer<>("postgres:18-alpine")
            .withEnv("POSTGRES_PASSWORD", "isolated-test")
            .withExposedPorts(5432)
            .waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*\\n", 2))
            .withStartupTimeout(Duration.ofMinutes(2));
    private static JdbcTemplate jdbc;
    private static LifeAchievementSource source;
    private static IGoalMapper goals;

    @BeforeAll
    static void setUp() throws Exception {
        POSTGRES.start();
        var db = new PGSimpleDataSource();
        db.setURL("jdbc:postgresql://" + POSTGRES.getHost() + ":" + POSTGRES.getMappedPort(5432)
                + "/postgres?stringtype=unspecified");
        db.setUser("postgres");
        db.setPassword("isolated-test");
        jdbc = new JdbcTemplate(db);
        CurrentSchema.initializePostgresFixture(jdbc);
        var config = new MybatisConfiguration();
        config.setMapUnderscoreToCamelCase(true);
        config.addMapper(LifeAchievementMapper.class);
        config.addMapper(IGoalMapper.class);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(db);
        factory.setConfiguration(config);
        var session = new SqlSessionTemplate(factory.getObject());
        source = new LifeAchievementSource(session.getMapper(LifeAchievementMapper.class));
        goals = session.getMapper(IGoalMapper.class);
    }

    @AfterAll
    static void tearDown() {
        POSTGRES.stop();
    }

    @Test
    void 闪念按自然月去重天数且笔记跨年连续周按首篇日期判定() {
        jdbc.update("""
                INSERT INTO thought(id,user_id,content,create_time)
                SELECT i, 36, 'x', DATE '2026-01-01' + ((i-1)/5) FROM generate_series(1,101) i
                """);
        jdbc.update("""
                INSERT INTO thought(id,user_id,content,create_time,is_deleted) VALUES
                (102,36,'x','2025-12-31',0), (103,36,'x','2025-12-30',1),
                (104,36,'x','2026-12-21',0), (105,999,'x','2025-12-29',0)
                """);
        jdbc.update("""
                INSERT INTO memo(id,user_id,create_time)
                SELECT i, 36, DATE '2025-12-07' + ((i-1)/12)*7 FROM generate_series(1,108) i
                """);
        jdbc.update("""
                INSERT INTO memo(id,user_id,create_time,is_deleted) VALUES
                (109,36,'2025-12-10',0), (110,36,'2026-04-01',0),
                (111,36,'2025-12-01',1), (112,999,'2025-12-01',0)
                """);
        var result = source.evaluate(36, TODAY);
        check(result, "36", 102, "2025-12-31");
        check(result, "37", 102, "2026-01-06");
        check(result, "38", 102, "2026-01-20");
        check(result, "39", 21, "2026-01-20");
        check(result, "40", 110, "2025-12-07");
        check(result, "41", 110, "2025-12-21");
        check(result, "42", 110, "2026-02-01");
        check(result, "43", 9, "2026-01-25");
    }

    @Test
    void 待办不计重新打开或未来完成项且截止日当日完成也算按时() {
        jdbc.update("""
                INSERT INTO task(id,user_id,title,status,completed_at,due_date)
                SELECT i,44,'x',2,DATE '2026-01-01'+((i-1)/10)+TIME '23:59',
                       CASE WHEN i <= 30 THEN DATE '2026-01-03' WHEN i = 31 THEN DATE '2026-01-01' END
                FROM generate_series(1,1001) i
                """);
        jdbc.update("""
                INSERT INTO task(id,user_id,title,status,completed_at,is_deleted) VALUES
                (1002,44,'x',1,NULL,0), (1003,44,'x',2,'2026-12-21',0),
                (1004,44,'x',2,'2025-12-01',1), (1005,999,'x',2,'2025-12-01',0)
                """);
        var result = source.evaluate(44, TODAY);
        check(result, "44", 1001, "2026-01-01");
        check(result, "45", 1001, "2026-01-10");
        check(result, "46", 1001, "2026-04-10");
        check(result, "47", 30, "2026-01-03");
    }

    @Test
    void 目标取顶层与直接子目标的最晚完成日且未完成或未来子目标阻止解锁() {
        jdbc.update("""
                INSERT INTO goal(id,user_id,parent_id,status,completed_at,is_deleted) VALUES
                (1,48,NULL,'completed','2026-01-01',0), (2,48,1,'completed','2026-01-02',0),
                (3,48,1,'completed','2026-01-03',0), (4,48,1,'completed','2026-01-04',0),
                (5,48,1,'in_progress',NULL,0), (6,48,1,'completed','2027-01-06',0),
                (7,999,1,'in_progress',NULL,0), (8,48,1,'in_progress',NULL,1),
                (9,48,2,'in_progress',NULL,0), (10,48,NULL,'completed','2027-03-03',0),
                (11,48,NULL,'completed',NULL,0), (12,48,NULL,'in_progress',NULL,0)
                """);
        var result = source.evaluate(48, TODAY);
        check(result, "48", 2, "2026-01-01");
        check(result, "49", 2, null);
        check(result, "50", 0, null);
        jdbc.update("UPDATE goal SET is_deleted=1 WHERE id=5");
        check(source.evaluate(48, TODAY), "50", 0, null);
        jdbc.update("UPDATE goal SET is_deleted=1 WHERE id=6");
        check(source.evaluate(48, TODAY), "50", 1, "2026-01-04");
        jdbc.update("UPDATE goal SET completed_at=NULL WHERE id=2");
        check(source.evaluate(48, TODAY), "50", 1, null);
        jdbc.update("UPDATE goal SET is_deleted=1 WHERE id=2");
        check(source.evaluate(48, TODAY), "50", 0, null);
    }

    @Test
    void 客户端完成与重开目标同步完成时间编辑已完成目标不改达成日期() {
        jdbc.update("INSERT INTO sys_user(id,username,nickname) VALUES (50,'goal50','goal50')");
        var service = new GoalServiceImpl(new GoalProgressEvaluator(JsonMapper.builderWithJackson2Defaults().build(), null));
        ReflectionTestUtils.setField(service, "baseMapper", goals);
        var goal = new GoalEntity();
        goal.setTitle("累计记录");
        goal.setStatus(ProgressStatusEnum.COMPLETED);
        service.createForUser(50, goal);
        assertNotNull(goal.getCompletedAt());
        jdbc.update("UPDATE goal SET completed_at='2025-06-02' WHERE user_id=50");
        var update = new GoalUpdateReq();
        update.setId(goal.getId());
        update.setTitle("修改标题");
        update.setStatus(ProgressStatusEnum.COMPLETED);
        service.updateForUser(50, update);
        check(source.evaluate(50, TODAY), "48", 1, "2025-06-02");
        update.setStatus(ProgressStatusEnum.IN_PROGRESS);
        assertNull(service.updateForUser(50, update).getCompletedAt());
        check(source.evaluate(50, TODAY), "48", 0, null);
        update.setStatus(ProgressStatusEnum.COMPLETED);
        assertNotNull(service.updateForUser(50, update).getCompletedAt());
    }

    @Test
    void 活动去重城市和类型跳过空评价与未来日期并按里程碑开始日期去重年份() {
        jdbc.update("""
                INSERT INTO event_record(id,user_id,title,event_type,event_date,city,venue,ticket_price,review)
                SELECT i,51,'x',CASE WHEN i=6 THEN ' 1 ' ELSE i::text END,DATE '2026-12-10'+i,
                       CASE WHEN i=2 THEN ' 1 ' ELSE i::text END,'a',0,
                       CASE WHEN i=1 THEN '　 ' WHEN i=2 THEN NULL WHEN i=3 THEN E'\\t' ELSE '好' END
                FROM generate_series(1,11) i
                """);
        jdbc.update("""
                INSERT INTO milestone(id,user_id,title,date,is_deleted) VALUES
                (1,51,'x','2021-11-01',0), (2,51,'x','2021-12-01',0),
                (3,51,'x','2022-12-01',0), (4,51,'x','2023-12-01',0),
                (5,51,'x','2024-12-01',0), (6,51,'x','2026-12-20',0),
                (7,51,'x','2027-12-01',0), (8,51,'x','2025-12-01',1), (9,999,'x','2020-12-01',0)
                """);
        var result = source.evaluate(51, TODAY);
        check(result, "51", 10, "2026-12-11");
        check(result, "52", 10, "2026-12-20");
        check(result, "53", 9, "2026-12-14");
        check(result, "54", 9, "2026-12-15");
        check(result, "55", 7, "2026-12-18");
        check(result, "56", 6, "2021-11-01");
        check(result, "57", 5, "2026-12-20");
        var empty = source.evaluate(777, TODAY);
        assertEquals(22, empty.size());
        assertTrue(empty.values().stream().allMatch(row -> row.current() == 0 && row.reachedOn() == null));
    }

    private static void check(Map<String, AchievementProgress> result, String code, int current, String day) {
        assertEquals(current, result.get(code).current(), code);
        assertEquals(day == null ? null : LocalDate.parse(day), result.get(code).reachedOn(), code);
    }
}
