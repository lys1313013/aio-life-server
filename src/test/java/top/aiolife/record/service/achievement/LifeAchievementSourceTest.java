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
import top.aiolife.record.mapper.DeviceAchievementMapper;
import top.aiolife.record.mapper.IGoalMapper;
import top.aiolife.record.mapper.LifeAchievementMapper;
import top.aiolife.record.mapper.WardrobeAchievementMapper;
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
    private static DeviceAchievementSource devices;
    private static WardrobeAchievementSource wardrobe;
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
        config.addMapper(DeviceAchievementMapper.class);
        config.addMapper(WardrobeAchievementMapper.class);
        config.addMapper(IGoalMapper.class);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(db);
        factory.setConfiguration(config);
        var session = new SqlSessionTemplate(factory.getObject());
        source = new LifeAchievementSource(session.getMapper(LifeAchievementMapper.class));
        devices = new DeviceAchievementSource(session.getMapper(DeviceAchievementMapper.class));
        wardrobe = new WardrobeAchievementSource(session.getMapper(WardrobeAchievementMapper.class));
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

    @Test
    void 衣橱按录入日回算并去重分类颜色季节且只计自己的有效照片() {
        jdbc.update("""
                INSERT INTO wardrobe_category(id,name,user_id,is_deleted)
                SELECT 81000+i, '分类'||i, CASE WHEN i=1 THEN NULL WHEN i=6 THEN 999 ELSE 151 END,
                       CASE WHEN i=7 THEN 1 ELSE 0 END FROM generate_series(1,7) i
                """);
        jdbc.update("""
                INSERT INTO wardrobe_item(id,user_id,name,create_time,category_id,color,season,rating)
                SELECT 82000+i,151,'衣物',DATE '2026-01-01'+((i-1)/2),81001+(i%7),
                       CASE WHEN i=8 THEN ' 1 ' WHEN i>8 THEN '　' ELSE i::text END,
                       CASE WHEN i=1 THEN '["春","夏"]'::jsonb WHEN i=2 THEN '["夏","秋","冬"]'::jsonb END,
                       CASE WHEN i<=5 THEN 5 ELSE 4 END FROM generate_series(1,50) i
                """);
        jdbc.update("""
                INSERT INTO wardrobe_item(id,user_id,name,create_time,is_deleted) VALUES
                (82100,151,'删除','2025-01-01',1),(82101,999,'他人','2025-01-01',0),(82102,151,'未来','2026-12-21',0)
                """);
        jdbc.update("""
                INSERT INTO attachment(id,user_id,biz_type,biz_id,file_key,storage_object_id,is_deleted)
                SELECT 83000+i,CASE WHEN i=11 THEN 999 ELSE 151 END,'wardrobe_item_cover',
                       CASE WHEN i<>12 THEN 82000+i END,gen_random_uuid(),84000+i,CASE WHEN i=13 THEN 1 ELSE 0 END
                FROM generate_series(1,13) i
                """);
        var result = wardrobe.evaluate(151, TODAY);
        check(result, "151", 50, "2026-01-01");
        check(result, "152", 50, "2026-01-05");
        check(result, "153", 50, "2026-01-25");
        check(result, "154", 5, null);
        check(result, "155", 7, null);
        check(result, "156", 4, null);
        check(result, "157", 10, null);
        check(result, "158", 5, null);
        check(result, "159", 0, null);
        var empty = wardrobe.evaluate(777, TODAY);
        assertEquals(9, empty.size());
        assertTrue(empty.values().stream().allMatch(row -> row.current() == 0 && row.reachedOn() == null));
    }

    @Test
    void 旧衣知己要求同件衣物在购入满三周年时仍在使用且有五颗心() {
        jdbc.update("""
                INSERT INTO wardrobe_item(id,user_id,name,create_time,purchase_date,rating,status) VALUES
                (85101,159,'风衣','2026-01-01','2023-12-20',5,'1'),
                (85102,159,'围巾','2026-01-01','2020-01-01',5,'4'),
                (85103,159,'衬衫','2026-01-01','2020-01-01',4,'1'),
                (85104,159,'手套','2026-01-01',NULL,5,'1')
                """);
        check(wardrobe.evaluate(159, TODAY.minusDays(1)), "159", 0, null);
        check(wardrobe.evaluate(159, TODAY), "159", 1, null);
        jdbc.update("UPDATE wardrobe_item SET status='3' WHERE id=85101");
        check(wardrobe.evaluate(159, TODAY), "159", 0, null);
    }

    @Test
    void 设备按录入日回算且只计有效类型非空配置和本人已绑定照片() {
        jdbc.update("""
                INSERT INTO user_dict_data(id,user_id,dict_type,dict_label,is_deleted)
                SELECT 86000+i,CASE WHEN i=1 THEN NULL WHEN i=6 THEN 999 ELSE 160 END,
                       CASE WHEN i=8 THEN 'other' ELSE 'device_type' END,'类型'||i,CASE WHEN i=7 THEN 1 ELSE 0 END
                FROM generate_series(1,8) i
                """);
        jdbc.update("""
                INSERT INTO device(id,user_id,name,create_time,type,spec)
                SELECT 87000+i,160,'设备',DATE '2026-01-01'+((i-1)/2),(86001+i%8)::text,
                       CASE WHEN i<=3 THEN '16 GB' WHEN i<=5 THEN '　 ' END
                FROM generate_series(1,10) i
                """);
        jdbc.update("""
                INSERT INTO device(id,user_id,name,create_time,is_deleted) VALUES
                (87100,160,'删除','2025-01-01',1),(87101,999,'他人','2025-01-01',0),(87102,160,'未来','2026-12-21',0)
                """);
        jdbc.update("""
                INSERT INTO attachment(id,user_id,biz_type,biz_id,file_key,storage_object_id,is_deleted)
                SELECT 88000+i,CASE WHEN i=6 THEN 999 ELSE 160 END,'device_cover',
                       CASE WHEN i<>7 THEN 87000+i END,gen_random_uuid(),89000+i,CASE WHEN i=8 THEN 1 ELSE 0 END
                FROM generate_series(1,8) i
                """);
        var result = devices.evaluate(160, TODAY);
        check(result, "160", 10, "2026-01-01");
        check(result, "161", 10, "2026-01-05");
        check(result, "162", 5, null);
        check(result, "163", 3, null);
        check(result, "164", 5, null);
        var empty = devices.evaluate(777, TODAY);
        assertEquals(9, empty.size());
        assertTrue(empty.values().stream().allMatch(row -> row.current() == 0 && row.reachedOn() == null));
    }

    @Test
    void 设备按单台最长时长及最早达成日计算且未来退役日不提前授予() {
        jdbc.update("""
                INSERT INTO device(id,user_id,name,create_time,purchase_date,end_date,purchase_price,status,rating)
                VALUES (89001,165,'电脑','2026-01-01','2021-12-20','2026-12-21',NULL,'1',5),
                       (89002,165,'耳机','2026-01-01','2019-01-01','2022-01-01',0,'2',5),
                       (89003,165,'闲置','2026-01-01','2015-01-01',NULL,10,'4',5),
                       (89004,165,'未来','2026-01-01','2027-01-01',NULL,10,'1',5)
                """);
        check(devices.evaluate(165, TODAY.minusDays(1)), "168", 0, null);
        var result = devices.evaluate(165, TODAY);
        check(result, "165", 1826, LocalDate.of(2019, 1, 1).plusDays(1000).toString());
        check(result, "166", 0, null);
        check(result, "167", 1, "2022-01-01");
        check(result, "168", 1, null);
        check(devices.evaluate(165, TODAY.plusDays(1)), "168", 0, null);
    }

    @Test
    void 日均一元按原价判断并在实际退役日停止计时() {
        jdbc.update("""
                INSERT INTO device(id,user_id,name,create_time,purchase_date,end_date,purchase_price,status)
                VALUES (89101,166,'手机','2025-12-20','2025-12-20','2026-12-21',365.01,'1'),
                       (89102,166,'手表','2025-12-20','2025-12-20','2026-12-19',1,'2')
                """);
        var before = devices.evaluate(166, TODAY);
        check(before, "165", 365, null);
        check(before, "166", 0, null);
        check(before, "167", 0, null);
        var retired = devices.evaluate(166, TODAY.plusDays(10));
        check(retired, "165", 366, null);
        check(retired, "166", 1, "2026-12-21");
        check(retired, "167", 1, "2026-12-21");
    }

    private static void check(Map<String, AchievementProgress> result, String code, int current, String day) {
        assertEquals(current, result.get(code).current(), code);
        assertEquals(day == null ? null : LocalDate.parse(day), result.get(code).reachedOn(), code);
    }
}
