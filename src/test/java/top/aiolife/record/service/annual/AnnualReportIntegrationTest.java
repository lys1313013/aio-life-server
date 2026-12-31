package top.aiolife.record.service.annual;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import top.aiolife.config.JsonConfig;
import top.aiolife.core.exception.SecondaryLockRequiredException;
import top.aiolife.record.mapper.AnnualReportMapper;
import top.aiolife.record.mapper.UserThirdPartyAccountMapper;
import top.aiolife.record.pojo.entity.TimeTrackerCategoryEntity;
import top.aiolife.record.pojo.entity.UserDictDataEntity;
import top.aiolife.record.pojo.vo.AnnualReportVO.Category;
import top.aiolife.record.pojo.vo.AnnualReportVO.Exercise;
import top.aiolife.record.pojo.vo.AnnualReportVO.Footprints;
import top.aiolife.record.pojo.vo.AnnualReportVO.Items;
import top.aiolife.record.pojo.vo.AnnualReportVO.Works;
import top.aiolife.record.service.ITimeTrackerCategoryService;
import top.aiolife.record.service.UserDictDataService;
import top.aiolife.sso.mapper.UserSecondaryLockMenuMapper;
import top.aiolife.sso.service.IUserService;
import top.aiolife.sso.service.SecondaryLockMenuResolver;
import top.aiolife.support.PostgresFixture;
import top.aiolife.system.mapper.ISysMenuMapper;
import top.aiolife.system.service.MenuAccessReader;
import top.aiolife.system.service.impl.MenuServiceImpl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 使用迁移后的 PostgreSQL 18、真实菜单和 Mapper，时间、分类和会话授权由测试控制。 */
class AnnualReportIntegrationTest {
    private final LocalDateTime now = LocalDateTime.of(2024, 3, 1, 1, 30, 30);
    private final IUserService users = mock(IUserService.class);
    private JdbcTemplate db;
    private AnnualReportService service;

    @BeforeEach
    void prepare() throws Exception {
        var source = PostgresFixture.create();
        db = new JdbcTemplate(source);
        // PostgresFixture 只加载基线 DDL 和后续增量，此处补入基线菜单。
        db.execute(Files.readString(Path.of("sql/migrations/V20261110_02_006__menus.sql")));
        db.execute("DELETE FROM sys_menu WHERE id IN (1303,1304,1508,1913,2000,2301,2304)");
        // 这两个增量早于测试补入的父菜单，补齐相同的菜单节点。
        db.execute("""
                INSERT INTO sys_menu (id,parent_id,name,path,component,meta,visible_clients) VALUES
                    (1704,1700,'Household','/household','household/index','{"title":"生活用品"}',3),
                    (1514,1500,'DailyStatus','/record/daily-status','my-hub/daily-status/index','{"title":"每日状态"}',3)
                ON CONFLICT (id) DO NOTHING;
                """);
        var config = new MybatisConfiguration();
        config.setMapUnderscoreToCamelCase(true);
        config.addMapper(AnnualReportMapper.class);
        config.addMapper(ISysMenuMapper.class);
        config.addMapper(UserThirdPartyAccountMapper.class);
        config.addMapper(UserSecondaryLockMenuMapper.class);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setConfiguration(config);
        factory.setDataSource(source);
        var session = new SqlSessionTemplate(factory.getObject());
        var menuMapper = session.getMapper(ISysMenuMapper.class);
        var reader = new MenuAccessReader(menuMapper);
        var menus = new MenuServiceImpl(
                menuMapper, session.getMapper(UserThirdPartyAccountMapper.class), JsonConfig.apiMapper(), reader);
        var locks = new SecondaryLockMenuResolver(session.getMapper(UserSecondaryLockMenuMapper.class), reader);
        when(users.listRoles(1L)).thenReturn(List.of("user"));
        var categories = mock(ITimeTrackerCategoryService.class);
        var root = new TimeTrackerCategoryEntity();
        root.setId(11L);
        root.setName("学习");
        var child = new TimeTrackerCategoryEntity();
        child.setId(12L);
        child.setName("法语");
        child.setParentId(11L);
        var unnamed = new TimeTrackerCategoryEntity();
        unnamed.setId(13L);
        var otherCategories = Stream.of(14L, 15L, 16L, 17L, 18L).map(id -> {
            var category = new TimeTrackerCategoryEntity();
            category.setId(id);
            category.setName("分类" + id);
            return category;
        });
        when(categories.listUserCategories(1L))
                .thenReturn(Stream.concat(Stream.of(root, child, unnamed), otherCategories)
                        .toList());
        var dictionaries = mock(UserDictDataService.class);
        var item = new UserDictDataEntity();
        item.setId(7L);
        item.setDictLabel("骑行");
        var unlabeled = new UserDictDataEntity();
        unlabeled.setId(8L);
        when(dictionaries.listUserVisibleDictData(1L, "exercise_type", true)).thenReturn(List.of(item, unlabeled));
        service = new AnnualReportService(
                new AnnualReportAccess(menus, users, locks),
                session.getMapper(AnnualReportMapper.class),
                categories,
                dictionaries);
    }

    @Test
    void 闰日连续记录跨月去重且今天只算已过去的分钟() {
        db.execute("""
                INSERT INTO time_record(id,user_id,date,category_id,start_minute,end_minute,duration_minutes,is_deleted) VALUES
                  (1,1,'2023-12-31',11,0,1439,1440,0),(2,1,'2024-02-28',11,20,20,1,0),
                  (3,1,'2024-02-29',12,0,59,60,0),(4,1,'2024-02-29',11,30,119,90,0),
                  (5,1,'2024-03-01',11,60,119,60,0),(6,1,'2024-03-01',12,90,149,60,0),
                  (7,1,'2024-03-02',11,0,9,10,0),(8,2,'2024-01-01',11,0,9,10,0),
                  (9,1,'2024-01-02',11,0,9,10,1);
                INSERT INTO exercise_record(id,user_id,exercise_date,exercise_type_id,exercise_count) VALUES
                  (1,1,'2024-02-29',7,2),(2,1,'2024-02-29',7,1),(3,1,'2024-03-01',7,3),
                  (4,1,'2024-01-10',7,0),(5,1,'2024-02-29',8,100);
                INSERT INTO memo(id,user_id,create_time,content,hidden_content,is_deleted) VALUES
                  (1,1,'2024-02-29','私人内容',0,0),(2,1,'2024-01-15','隐藏',1,0),
                  (3,1,'2024-01-01','已删',0,1),(4,1,'2024-03-01 02:00','未来',0,0);
                INSERT INTO thought(id,user_id,create_time,content,hidden_content) VALUES
                  (1,1,'2024-01-01','想法',0),(2,1,'2024-01-01','另一条',0),(3,1,'2024-01-02','隐藏',1);
                """);
        var report = service.report(1L, null, now);
        assertEquals(4, report.activeDays());
        assertEquals(List.of(1, 2, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0), report.monthlyDays());
        assertEquals(LocalDate.of(2024, 1, 1), report.first().date());
        assertEquals(List.of("thought"), report.first().sources());
        assertEquals(3, report.streakDays());
        assertEquals(LocalDate.of(2024, 2, 28), report.streakStart());
        assertEquals(LocalDate.of(2024, 2, 29), report.moment().date());
        assertEquals(List.of("time", "exercise", "memo"), report.moment().sources());
        assertEquals(151, report.time().minutes());
        assertEquals(List.of(new Category("学习", 151)), report.time().categories());
        assertEquals(new Exercise(2, "骑行", 2), report.exercise());
        assertEquals(1, report.memos());
        assertEquals(2, report.thoughts());
        assertEquals(1440, service.report(1L, 2023, now).time().minutes());
        assertNull(service.report(1L, null, now.withHour(0).withMinute(0).withDayOfYear(1))
                .time());
        assertFalse(JsonConfig.apiMapper().writeValueAsString(report).contains("私人内容"));
    }

    @Test
    void 历史分类缺名或已删时仍统计时长和运动日() {
        db.execute("""
                INSERT INTO time_record(id,user_id,date,category_id,start_minute,end_minute,duration_minutes) VALUES
                  (1,1,'2024-02-29',13,0,29,30),(2,1,'2024-02-29',99,10,44,35),
                  (3,1,'2024-02-29',NULL,45,59,15),(4,1,'2024-02-29',12,60,119,60);
                INSERT INTO exercise_record(id,user_id,exercise_date,exercise_type_id,exercise_count)
                  VALUES(1,1,'2024-02-29',8,1);
                """);
        var report = service.report(1L, 2024, now);
        assertEquals(1, report.activeDays());
        assertEquals(120, report.time().minutes());
        assertEquals(
                List.of(new Category("学习", 60), new Category("未分类", 60)),
                report.time().categories());
        assertEquals(new Exercise(1, null, 0), report.exercise());
    }

    @Test
    void 按完成日期合并同平台作品且不把待办或子目标算作达成() {
        db.execute("""
                INSERT INTO read_record(id,user_id,title,type,status,finish_date,url) VALUES
                  (1,1,'第一本',1,'completed','2024-01-02','https://book.douban.com/subject/1234567/'),
                  (2,1,'另一版',1,'completed','2024-01-04','https://book.douban.com/subject/1234567/'),
                  (3,1,'本地书',1,'completed','2024-01-02',NULL),(4,1,'文章',2,'completed','2024-01-01',NULL),
                  (5,1,'阅读中',1,'in_progress','2024-01-01',NULL),(6,1,'日期未知',1,'completed',NULL,NULL);
                INSERT INTO movie(id,user_id,title,type,status,finish_date) VALUES
                  (1,1,'一场电影',1,'completed','2024-02-01'), (2,1,'剧集',2,'completed','2024-02-01'),
                  (3,2,'其他账号',1,'completed','2024-02-02');
                INSERT INTO task(id,user_id,title,status,completed_at) VALUES
                  (1,1,'已办',2,'2024-01-02'), (2,1,'在做',1,NULL), (3,1,'去年',2,'2023-12-31 23:59:59');
                INSERT INTO goal(id,user_id,status,completed_at,parent_id) VALUES
                  (1,1,'completed','2024-01-02',NULL), (2,1,'completed','2024-01-03',1);
                INSERT INTO event_record(id,user_id,title,event_date,city,event_type,venue,ticket_price)
                  VALUES (1,1,'音乐节','2024-02-01','成都','演出','公园',0);
                INSERT INTO milestone(id,user_id,title,date) VALUES (1,1,'出发','2024-02-01');
                """);
        var report = service.report(1L, 2024, now);
        assertEquals(2, report.activeDays());
        assertEquals(new Works(2, LocalDate.of(2024, 1, 2), "第一本"), report.books());
        assertEquals(new Works(2, LocalDate.of(2024, 2, 1), "一场电影"), report.movies());
        assertEquals(1, report.tasks());
        assertEquals(1, report.goals());
        assertEquals(1, report.events());
        assertEquals(1, report.milestones());
        assertEquals(LocalDate.of(2024, 1, 2), report.moment().date());
        var json = JsonConfig.apiMapper().valueToTree(report);
        assertTrue(json.get("activeDays").isIntegralNumber());
        assertEquals("2024-01-02", json.at("/first/date").asString());
        assertEquals(List.of("book", "task", "goal"), report.first().sources());
    }

    @Test
    void 父子锁全部通过才纳入统计且移除权限立即撤下来源() {
        db.execute("""
                INSERT INTO memo(id,user_id,create_time) VALUES(1,1,'2024-01-02');
                INSERT INTO time_record(id,user_id,date,start_minute,end_minute,duration_minutes)
                  VALUES(1,1,'2024-01-03',1,2,2);
                INSERT INTO user_secondary_lock_menu(id,user_id,menu_id) VALUES(1,1,1500),(2,1,1504),(3,1,2201);
                """);
        var empty = service.report(1L, 2024, now);
        assertEquals(0, empty.activeDays());
        assertNull(empty.first());
        assertNull(empty.streakStart());
        assertNull(empty.moment());
        assertNull(empty.time());
        assertEquals("/profile/category-management", empty.lockedMenuPath());
        when(users.getSecondaryUnlocks(1L)).thenReturn(Map.of("/record", 5000, "/profile/category-management", 3000));
        var partial = service.report(1L, null, now);
        assertEquals(1, partial.activeDays());
        assertEquals(List.of("time"), partial.first().sources());
        assertEquals(0, partial.memos());
        assertEquals("/record/memo", partial.lockedMenuPath());
        assertEquals(3000, partial.expiresInMillis());
        when(users.getSecondaryUnlocks(1L))
                .thenReturn(Map.of("/record", 5000, "/record/memo", 400, "/profile/category-management", 3000));
        var all = service.report(1L, null, now);
        assertEquals(2, all.activeDays());
        assertEquals(400, all.expiresInMillis());
        assertNull(all.lockedMenuPath());
        db.update("UPDATE sys_menu SET roles='admin' WHERE id=1500");
        assertEquals(0, service.report(1L, 2024, now).memos());
        db.update("UPDATE sys_menu SET meta=meta || '{\"requiredBindingPlatform\":\"github\"}'::jsonb WHERE id=1301");
        assertEquals(0, service.report(1L, 2024, now).activeDays());
        db.update("INSERT INTO user_secondary_lock_menu(id,user_id,menu_id) VALUES(4,1,2200)");
        assertThrows(SecondaryLockRequiredException.class, () -> service.report(1L, 2024, now));
        db.update("UPDATE sys_menu SET visible_clients=1 WHERE id=2200");
        assertThrows(ResponseStatusException.class, () -> service.report(1L, 2024, now));
    }

    @Test
    void 前五个一级分类按分钟排序且总时长包含未展示的分类() {
        db.execute("""
                INSERT INTO time_record(id,user_id,date,category_id,start_minute,end_minute,duration_minutes)
                SELECT n,1,'2024-02-29',n,10*n,10*n+(n-13),n-12 FROM generate_series(14,18) n;
                INSERT INTO time_record(id,user_id,date,category_id,start_minute,end_minute,duration_minutes)
                VALUES (1,1,'2024-02-29',11,0,4,5),(2,1,'2024-02-29',12,5,9,5);
                """);
        var time = service.report(1L, 2024, now).time();
        assertEquals(30, time.minutes());
        assertEquals(
                List.of(
                        new Category("学习", 10),
                        new Category("分类18", 6),
                        new Category("分类17", 5),
                        new Category("分类16", 4),
                        new Category("分类15", 3)),
                time.categories());
    }

    @Test
    void 物品日期缺失按录入日且衣橱解锁同时保护衣物与搭配() {
        db.execute("""
                INSERT INTO device(id,user_id,name,purchase_date,create_time,is_deleted) VALUES
                  (1,1,'相机','2024-01-06','2024-02-01',0),(2,1,'手机',NULL,'2024-01-30',0),
                  (3,1,'跨年','2023-12-12','2024-02-12',0),(4,1,'将来',NULL,'2024-03-01 23:00',0),
                  (5,2,'别人的','2024-01-01','2024-01-01',0),(6,1,'删除','2024-01-02','2024-01-02',1);
                INSERT INTO wardrobe_item(id,user_id,name,purchase_date,create_time) VALUES
                  (1,1,'大衣','2024-02-29','2024-03-01'),(2,1,'帽子',NULL,'2024-02-29'),(3,1,'未来','2024-04-01','2024-02-29');
                INSERT INTO wardrobe_outfit(id,user_id,name,create_time) VALUES (1,1,'搭配名称','2024-02-29');
                INSERT INTO household_item(id,user_id,name,purchase_date,start_date,status,create_time)
                    VALUES (1,1,'保温杯',NULL,'2024-01-30',1,'2024-02-12');
                INSERT INTO membership_record(id,user_id,name,start_date,expiry_date)
                    VALUES(1,1,'会员名称','2024-02-28','2025-02-27');
                INSERT INTO user_secondary_lock_menu(id,user_id,menu_id) VALUES(1,1,1702);
                """);
        var locked = service.report(1L, 2024, now);
        assertNull(locked.clothes());
        assertEquals(0, locked.outfits());
        assertEquals(3, locked.activeDays());
        assertEquals("/wardrobe", locked.lockedMenuPath());
        assertEquals(new Items(2, LocalDate.of(2024, 1, 6), "相机"), locked.devices());
        assertEquals(new Items(1, LocalDate.of(2024, 1, 30), "保温杯"), locked.household());
        assertEquals(1, locked.memberships());
        when(users.getSecondaryUnlocks(1L)).thenReturn(Map.of("/wardrobe", 1234));
        var report = service.report(1L, 2024, now);
        assertEquals(new Items(2, LocalDate.of(2024, 2, 29), "大衣"), report.clothes());
        assertEquals(1, report.outfits());
        assertEquals(4, report.activeDays());
        assertEquals(1234, report.expiresInMillis());
        db.update("INSERT INTO user_secondary_lock_menu(id,user_id,menu_id) VALUES(2,1,1700)");
        var hidden = service.report(1L, 2024, now);
        assertNull(hidden.devices());
        assertEquals(0, hidden.activeDays());
        assertEquals("/goods", hidden.lockedMenuPath());
    }

    @Test
    void 足迹按开始日期合并城市且不返回状态正文和具体地点() throws Exception {
        db.execute("""
                INSERT INTO life_footprint(id,user_id,start_date,end_date,city,place_name,longitude,latitude) VALUES
                  (1,1,'2024-01-09','2024-01-11','杭州','私密地点',100,30),
                  (2,1,'2024-02-26','2024-02-26','杭州','私密地点',100,30),
                  (3,1,'2024-02-26','2024-02-27','苏州','私密地点',100,30),
                  (4,1,'2023-12-28','2024-01-08','上海','私密地点',100,30),
                  (5,1,'2024-02-26','2024-02-29',NULL,'私密地点',100,30);
                INSERT INTO daily_status_record(id,user_id,status_date,status_text,create_user,update_user)
                  VALUES(1,1,'2024-02-26','私密状态',1,1);
                INSERT INTO honor_record(id,user_id,honor_date,title,is_public)
                  VALUES(1,1,'2024-02-26','荣誉名称',1),(2,1,'2024-01-03','私密荣誉',0);
                """);
        var report = service.report(1L, 2024, now);
        assertEquals(new Footprints(4, 2), report.footprints());
        assertEquals(1, report.statusDays());
        assertEquals(1, report.honors());
        assertEquals(2, report.activeDays());
        assertEquals(List.of("footprint", "status", "honor"), report.moment().sources());
        assertFalse(JsonConfig.apiMapper().writeValueAsString(report).contains("私密"));
    }

    @Test
    void 未到年份和越界年份拒绝且空年不造记录() {
        assertThrows(IllegalArgumentException.class, () -> service.report(1L, 1899, now));
        assertThrows(IllegalArgumentException.class, () -> service.report(1L, 2025, now));
        var empty = service.report(1L, 2023, now);
        assertEquals(0, empty.activeDays());
        assertEquals(0, empty.streakDays());
        assertEquals(LocalDate.of(2023, 12, 31), empty.through());
        assertNull(empty.books());
    }
}
