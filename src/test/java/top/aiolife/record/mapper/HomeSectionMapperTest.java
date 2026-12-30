package top.aiolife.record.mapper;

import java.util.List;
import java.util.UUID;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import top.aiolife.core.pojo.entity.BaseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 隔离 H2 真执行生产 Mapper SQL；不访问用户数据库。 */
class HomeSectionMapperTest {
    private JdbcTemplate jdbc;
    private SqlSession session;
    private HomeSectionMapper mapper;

    @BeforeEach
    void setUp() {
        var source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:home_sections_" + UUID.randomUUID()
                + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        jdbc = new JdbcTemplate(source);
        jdbc.execute(
                "CREATE TABLE memo (id BIGINT, user_id BIGINT, title VARCHAR(255), content TEXT, hidden_content BOOLEAN, update_time TIMESTAMP, is_deleted INT DEFAULT 0)");
        jdbc.execute(
                "CREATE TABLE b_video (id BIGINT, user_id BIGINT, title VARCHAR(255), url VARCHAR(512), bvid VARCHAR(64), current_episode INT, episodes INT, watched_duration_seconds INT, duration_seconds INT, last_watched TIMESTAMP, cover_state VARCHAR(16), update_time TIMESTAMP, create_time TIMESTAMP, status VARCHAR(32), is_deleted INT DEFAULT 0)");
        jdbc.execute(
                "CREATE TABLE device (id BIGINT, user_id BIGINT, name VARCHAR(255), type VARCHAR(32), purchase_date DATE, purchase_price DECIMAL(12,2), end_date DATE, status VARCHAR(16), is_deleted INT DEFAULT 0, is_pinned INT DEFAULT 0, rating INT DEFAULT 0)");
        jdbc.execute(
                "CREATE TABLE wardrobe_item (id BIGINT, user_id BIGINT, name VARCHAR(100), brand VARCHAR(100), color VARCHAR(50), size VARCHAR(20), purchase_date DATE, is_deleted INT DEFAULT 0, is_pinned INT DEFAULT 0, rating INT DEFAULT 0)");
        jdbc.execute(
                "CREATE TABLE attachment (id VARCHAR(32), file_key VARCHAR(36), biz_type VARCHAR(50), biz_id BIGINT, user_id BIGINT, is_deleted INT DEFAULT 0)");
        jdbc.execute(
                "CREATE TABLE import_job(id BIGINT,biz_type VARCHAR(50),biz_id BIGINT,state VARCHAR(16),create_time TIMESTAMP,is_deleted INT DEFAULT 0)");
        jdbc.execute(
                "CREATE TABLE income (user_id BIGINT, gross_amount DECIMAL(12,2), income_date DATE, is_deleted INT DEFAULT 0)");
        jdbc.execute(
                "CREATE TABLE expense (user_id BIGINT, bookkeeping_amount DECIMAL(12,2), expense_date DATE, expense_time TIME, is_deleted INT DEFAULT 0)");
        var configuration = new Configuration(new Environment("test", new JdbcTransactionFactory(), source));
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.addMapper(HomeSectionMapper.class);
        session = new SqlSessionFactoryBuilder().build(configuration).openSession();
        mapper = session.getMapper(HomeSectionMapper.class);
    }

    @AfterEach
    void tearDown() {
        if (session != null) {
            session.close();
        }
        if (jdbc != null) {
            jdbc.execute("DROP ALL OBJECTS");
        }
    }

    @Test
    void testMemos_最近三条稳定排序隔离用户和删除且不查询正文() {
        for (long id = 1; id <= 4; id++) {
            jdbc.update("INSERT INTO memo VALUES (?,1,?,'secret body',true,'2026-10-22 12:00:00',0)", id, "memo-" + id);
        }
        jdbc.update("INSERT INTO memo VALUES (5,2,'other','private',false,'2026-10-23 12:00:00',0)");
        jdbc.update("INSERT INTO memo VALUES (6,1,'deleted','private',false,'2026-10-23 12:00:00',1)");
        var rows = mapper.recentMemos(1);
        assertEquals(List.of(4L, 3L, 2L), rows.stream().map(BaseEntity::getId).toList());
        rows.forEach(row -> {
            assertNull(row.getContent());
            assertTrue(row.getHiddenContent());
        });
        // 正文列不存在时仍可执行，避免未来回归为 SELECT *。
        jdbc.execute("ALTER TABLE memo DROP COLUMN content");
        session.clearCache();
        assertEquals(3, mapper.recentMemos(1).size());
        assertTrue(mapper.recentMemos(99).isEmpty());
    }

    @Test
    void testVideos_只返回续看三条且按观看更新创建时间回退排序() {
        video(1, 1, "in_progress", 0, null, null, "2026-10-01 10:00:00");
        video(2, 1, "in_progress", 0, null, "2026-10-22 10:00:00", "2026-10-01 10:00:00");
        video(3, 1, "in_progress", 0, "2026-10-22 10:00:00", "2026-10-23 10:00:00", "2026-10-01 10:00:00");
        video(4, 1, "in_progress", 0, "2026-10-24 10:00:00", null, null);
        video(5, 2, "in_progress", 0, "2026-10-25 10:00:00", null, null);
        video(6, 1, "in_progress", 1, "2026-10-25 10:00:00", null, null);
        video(7, 1, "completed", 0, "2026-10-25 10:00:00", null, null);
        video(8, 1, "not_started", 0, "2026-10-25 10:00:00", null, null);
        assertEquals(
                List.of(4L, 3L, 2L),
                mapper.continuingVideos(1).stream().map(BaseEntity::getId).toList());
        assertTrue(mapper.continuingVideos(99).isEmpty());
    }

    private void video(long id, long user, String status, int deleted, String watched, String updated, String created) {
        jdbc.update(
                "INSERT INTO b_video (id,user_id,title,status,is_deleted,last_watched,update_time,create_time) VALUES (?,?,?,?,?,?,?,?)",
                id,
                user,
                "video-" + id,
                status,
                deleted,
                watched,
                updated,
                created);
    }

    @Test
    void testPinned_仅查询本人未删除的固定条目且不截断并按喜爱度日期和编号排序() {
        for (String table : List.of("device", "wardrobe_item")) {
            jdbc.update("INSERT INTO " + table + "(id,user_id,is_pinned,rating,purchase_date,is_deleted) VALUES "
                    + "(1,1,1,5,NULL,0),(2,1,1,3,'2026-10-22',0),(3,1,1,3,'2026-10-22',0),"
                    + "(4,1,1,3,'2026-10-20',0),(5,2,1,5,NULL,0),(6,1,1,5,NULL,1),(7,1,0,5,NULL,0)");
        }
        jdbc.update("UPDATE device SET status='4' WHERE id=1");
        var order = List.of(1L, 3L, 2L, 4L);
        assertEquals(
                order, mapper.pinnedDevices(1).stream().map(BaseEntity::getId).toList());
        assertEquals(
                order, mapper.pinnedGarments(1).stream().map(row -> row.getId()).toList());
        assertTrue(mapper.pinnedDevices(99).isEmpty());
        assertTrue(mapper.pinnedGarments(99).isEmpty());
    }

    @Test
    void testImages_查询返回存储文件ID与封面状态而非原图地址() {
        jdbc.update(
                "INSERT INTO b_video(id,user_id,title,status,last_watched,cover_state) VALUES (1,7,'video','in_progress','2026-10-22 12:00:00','READY')");
        jdbc.update(
                "INSERT INTO device(id,user_id,name,type,status,is_pinned) VALUES (1,7,'device','9007199254740993','1',1)");
        jdbc.update(
                "INSERT INTO attachment(id,file_key,biz_type,biz_id,user_id) VALUES ('9007199254740993','11111111-1111-4111-8111-111111111111','b_video_cover',1,7)");
        jdbc.update(
                "INSERT INTO attachment(id,file_key,biz_type,biz_id,user_id) VALUES ('9007199254740995','22222222-2222-4222-8222-222222222222','device_cover',1,7)");
        var video = mapper.continuingVideos(7).getFirst();
        assertEquals("11111111-1111-4111-8111-111111111111", video.getCoverFileId());
        assertEquals("READY", video.getCoverState());
        assertNull(video.getCover());
        var device = mapper.pinnedDevices(7).getFirst();
        assertEquals("22222222-2222-4222-8222-222222222222", device.getFileId());
        assertEquals("9007199254740993", device.getType());
    }
}
