package top.aiolife.record.service.achievement;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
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
import top.aiolife.record.mapper.AchievementMediaMapper;
import top.aiolife.record.mapper.AchievementMediaMapper.ReadingSpan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

/** 隔离库执行 Mapper 及实际的成就统计。只使用合成作品及阅读数据。 */
class MediaAchievementSourceTest {
    private static final LocalDate JAN = LocalDate.of(2025, 1, 1);
    private static final LocalDate END = LocalDate.of(2025, 12, 31);

    private JdbcTemplate jdbc;
    private SqlSession session;
    private AchievementMediaReader reader;
    private MediaAchievementSource source;

    @BeforeEach
    void setUp() {
        JdbcDataSource db = new JdbcDataSource();
        db.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE");
        var config = new Configuration(new Environment("test", new JdbcTransactionFactory(), db));
        config.setMapUnderscoreToCamelCase(true);
        config.addMapper(AchievementMediaMapper.class);
        session = new SqlSessionFactoryBuilder().build(config).openSession();
        session.getConnection();
        jdbc = new JdbcTemplate(db);
        for (String table : List.of("read_record", "movie")) {
            jdbc.execute("CREATE TABLE " + table + """
                     (id BIGINT, user_id BIGINT, type SMALLINT, status VARCHAR, platform VARCHAR,
                      external_key VARCHAR, start_date DATE, finish_date DATE, is_deleted SMALLINT)
                    """);
        }
        jdbc.execute("""
                CREATE TABLE time_record (id BIGINT, user_id BIGINT, relate_id BIGINT, relate_type SMALLINT,
                  date DATE, start_minute INT, end_minute INT, is_deleted SMALLINT)
                """);
        jdbc.execute("""
                CREATE TABLE ranking_list (id BIGINT, publisher_code VARCHAR, list_key VARCHAR,
                  last_sync_time TIMESTAMP, is_deleted SMALLINT)
                """);
        jdbc.execute("""
                CREATE TABLE ranking_list_item (ranking_list_id BIGINT, creative_work_id BIGINT, is_deleted SMALLINT)
                """);
        jdbc.execute("""
                CREATE TABLE creative_work (id BIGINT, platform VARCHAR, resource_type VARCHAR,
                  external_key VARCHAR, is_deleted SMALLINT)
                """);
        AchievementMediaMapper mapper = session.getMapper(AchievementMediaMapper.class);
        reader = new AchievementMediaReader(mapper);
        source = new MediaAchievementSource(reader, mapper);
    }

    @AfterEach
    void tearDown() {
        session.close();
    }

    @Test
    void evaluate_仅本人有效书籍和影视按来源去重且排除未来日期() {
        jdbc.update("""
                INSERT INTO read_record VALUES
                (1,1,1,'completed','douban','A',NULL,'2025-02-01',0),
                (2,1,1,'completed','douban','A','2024-01-02','2025-01-01',0),
                (3,1,1,'completed',NULL,NULL,NULL,NULL,0),
                (4,1,1,'completed',NULL,NULL,NULL,'2025-01-01',0),
                (5,1,2,'completed',NULL,NULL,NULL,'2025-01-03',0),
                (6,1,1,'completed',NULL,NULL,NULL,'2026-01-01',0),
                (7,2,1,'completed',NULL,NULL,NULL,'2025-01-03',0),
                (8,1,1,'completed',NULL,NULL,NULL,'2025-01-03',1),
                (9,1,1,'in_progress',NULL,NULL,NULL,NULL,0)
                """);
        jdbc.update("""
                INSERT INTO movie VALUES
                (1,1,1,'completed','douban','A',NULL,'2025-01-04',0),
                (2,1,1,'completed','douban','A',NULL,'2025-01-05',0),
                (3,1,1,'completed','douban','B',NULL,'2025-01-05',0),
                (4,1,1,'completed',NULL,NULL,NULL,'2025-01-05',0),
                (5,1,2,'completed',NULL,NULL,NULL,'2025-01-04',0),
                (6,1,3,'completed',NULL,NULL,NULL,'2025-01-01',0),
                (7,2,1,'completed',NULL,NULL,NULL,'2025-01-01',0)
                """);
        var result = source.evaluate(1, END);
        assertEquals(new AchievementProgress(3, JAN), result.get("01"));
        assertEquals(new AchievementProgress(1, JAN), result.get("63"));
        assertEquals(new AchievementProgress(1, JAN), result.get("65"));
        assertEquals(new AchievementProgress(3, JAN.plusDays(3)), result.get("11"));
        assertEquals(new AchievementProgress(2, JAN.plusDays(4)), result.get("17"));
        assertEquals(new AchievementProgress(1, JAN.plusDays(4)), result.get("66"));
        assertEquals(new AchievementProgress(1, null), result.get("19"));
        assertEquals(List.of(JAN, JAN), reader.read(1, END).finishedBooks());
        assertEquals(3, reader.read(1, END).finishedMovies().size());
        assertEquals(new AchievementProgress(0, null), source.evaluate(9, END).get("01"));
    }

    @Test
    void evaluate_分钟去重按书和跨书分开且夜读只取二十一点之后() {
        jdbc.update("""
                INSERT INTO read_record VALUES
                (1,1,1,'completed','douban','A',NULL,'2025-01-12',0),
                (2,1,1,'in_progress','douban','A',NULL,NULL,0),
                (3,1,1,'in_progress',NULL,NULL,NULL,NULL,0),
                (4,1,2,'completed',NULL,NULL,NULL,'2025-01-01',0),
                (5,1,1,'completed',NULL,NULL,NULL,'2025-01-01',1),
                (6,2,1,'completed',NULL,NULL,NULL,'2025-01-01',0)
                """);
        jdbc.update("""
                INSERT INTO time_record VALUES
                (1,1,4,1,'2025-01-01',0,19,0), (2,1,5,1,'2025-01-01',0,29,0),
                (3,1,6,1,'2025-01-01',0,34,0), (4,1,1,2,'2025-01-01',0,59,0),
                (5,1,1,1,'2025-01-01',0,89,1), (6,2,1,1,'2025-01-01',0,19,0),
                (7,1,1,1,'2026-01-01',0,99,0)
                """);
        for (int day = 0; day < 31; day++) {
            jdbc.update(
                    """
                    INSERT INTO time_record VALUES
                    (?,1,1,1,?,1259,1264,0), (?,1,2,1,?,1264,1269,0), (?,1,3,1,?,1266,?,0)
                    """,
                    day * 3 + 10,
                    JAN.plusDays(day),
                    day * 3 + 11,
                    JAN.plusDays(day),
                    day * 3 + 12,
                    JAN.plusDays(day),
                    day == 0 ? 1273 : 1274);
        }
        var result = source.evaluate(1, END);
        assertEquals(new AchievementProgress(31, JAN.plusDays(6)), result.get("06"));
        assertEquals(new AchievementProgress(30, JAN.plusDays(30)), result.get("07"));
        assertEquals(new AchievementProgress(31 * 16 - 1, null), result.get("08"));
        assertEquals(new AchievementProgress(31, JAN.plusDays(11)), result.get("10"));
        assertEquals(15, reader.read(1, END).readingMinutes().get(JAN));
    }

    @Test
    void summarize_当天只计入已经结束的分钟() {
        var spans =
                List.of(new ReadingSpan(1, null, null, JAN, 100, 160), new ReadingSpan(1, null, null, JAN, 130, 140));
        var stats = AchievementMediaReader.summarize(List.of(), spans, LocalDateTime.of(JAN, LocalTime.of(2, 0)));
        assertEquals(20, stats.minutes().get(JAN));
    }

    @Test
    void evaluate_跨年连续月和累计一百小时按首次达成日计算() {
        LocalDate start = JAN.minusMonths(4);
        for (int i = 0; i < 13; i++) {
            LocalDate date = start.plusMonths(i);
            for (String table : List.of("read_record", "movie")) {
                jdbc.update("INSERT INTO " + table + " VALUES (?,1,1,'completed',NULL,NULL,NULL,?,0)", i + 1, date);
            }
            jdbc.update("INSERT INTO time_record VALUES (?,1,1,1,?,0,599,0)", i + 1, date);
        }
        var result = source.evaluate(1, END);
        assertEquals(new AchievementProgress(7800, start.plusMonths(9)), result.get("08"));
        assertEquals(new AchievementProgress(13, start.plusMonths(11)), result.get("09"));
        assertEquals(result.get("09"), result.get("18"));
    }

    @Test
    void evaluate_榜单不同期次不能拼接且未完整同步时不更新() {
        jdbc.update("""
                INSERT INTO ranking_list VALUES (1,'douban','book_top250',CURRENT_TIMESTAMP,0),
                  (2,'douban','book_top250',CURRENT_TIMESTAMP,0),(3,'douban','movie_top250',CURRENT_TIMESTAMP,0),
                  (4,'douban','movie_top250',NULL,0)
                """);
        jdbc.update("""
                INSERT INTO creative_work SELECT x,'douban','book_subject',CAST(x AS VARCHAR),0 FROM SYSTEM_RANGE(1,500) AS r(x)
                """);
        jdbc.update("""
                INSERT INTO creative_work SELECT 500+x,'douban','movie_subject',CAST(x AS VARCHAR),0 FROM SYSTEM_RANGE(1,250) AS r(x)
                """);
        jdbc.update("""
                INSERT INTO ranking_list_item
                SELECT CASE WHEN x<=250 THEN 1 WHEN x<=500 THEN 2 ELSE 3 END, x,0 FROM SYSTEM_RANGE(1,749) AS r(x)
                """);
        jdbc.update("INSERT INTO ranking_list_item SELECT 4,500+x,0 FROM SYSTEM_RANGE(1,250) AS r(x)");
        jdbc.update("""
                INSERT INTO read_record SELECT x,1,1,'completed','douban',CAST(x AS VARCHAR),NULL,?,0
                FROM SYSTEM_RANGE(1,251) AS r(x)
                """, JAN);
        jdbc.update(
                "INSERT INTO movie SELECT x,1,1,'completed','douban',CAST(x AS VARCHAR),NULL,?,0 FROM SYSTEM_RANGE(1,250) AS r(x)",
                JAN);
        var result = source.evaluate(1, END);
        for (String code : List.of("67", "68", "05", "69", "70", "71")) {
            assertEquals(new AchievementProgress(250, JAN), result.get(code));
        }
        assertFalse(result.containsKey("14"));
        assertNull(result.get("16"));
        jdbc.update("INSERT INTO ranking_list_item VALUES (3,750,0)");
        session.clearCache();
        var after = source.evaluate(1, END);
        assertEquals(30, after.size());
        for (String code : List.of("72", "73", "14", "74", "15", "16")) {
            assertEquals(new AchievementProgress(250, JAN), after.get(code));
        }
    }
}
