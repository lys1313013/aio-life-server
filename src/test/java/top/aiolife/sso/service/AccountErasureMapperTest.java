package top.aiolife.sso.service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import top.aiolife.sso.mapper.AccountErasureMapper;
import top.aiolife.support.CurrentSchema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 从当前完整结构获得列清单，用真实 SQL 验证归属和软删除行清理，不连接实际用户数据库。 */
class AccountErasureMapperTest {
    @Test
    void 清理包括软删除记录且保留其他账号和公共预设() throws Exception {
        var source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:erase_" + UUID.randomUUID()
                + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=USER;DB_CLOSE_DELAY=-1");
        var jdbc = new JdbcTemplate(source);
        var tablePattern = Pattern.compile("(?ms)^CREATE TABLE \"([^\"]+)\" \\(\\n(.*?)^\\);");
        var columnPattern = Pattern.compile("(?m)^  \"([^\"]+)\"");
        var tables = new LinkedHashMap<String, List<String>>();
        var board = Files.readString(Path.of("sql/migrations/V20261219_01__rebuild_task_board.sql"));
        var matcher = tablePattern.matcher(CurrentSchema.baselineDdl() + "\n" + board);
        while (matcher.find()) {
            String table = matcher.group(1);
            // 基线中的专用配置表已由 V20261228_01 删除。
            if (table.equals("notification_channel_config")) {
                continue;
            }
            if (table.equals("task_column")
                    || table.equals("task_detail")
                    || (table.equals("task") && matcher.group(2).contains("\"column_id\""))) {
                continue;
            }
            var columns = columnPattern
                    .matcher(matcher.group(2))
                    .results()
                    .map(m -> m.group(1))
                    .toList();
            var definitions = columns.stream()
                    .map(column -> "\"" + column + "\" "
                            + (column.endsWith("_at") || column.endsWith("_time")
                                    ? "TIMESTAMP"
                                    : column.equals("id")
                                                    || column.endsWith("_id")
                                                    || column.equals("create_user")
                                                    || column.equals("is_deleted")
                                            ? "BIGINT"
                                            : "VARCHAR(500)"))
                    .toList();
            jdbc.execute("CREATE TABLE \"" + table + "\" (" + String.join(",", definitions) + ")");
            if (columns.contains("user_id") && !table.equals("attachment")) {
                tables.put(table, columns);
                jdbc.update("INSERT INTO \"" + table + "\" (id,user_id) VALUES(1,7),(2,8),(3,NULL)");
                if (columns.contains("is_deleted")) {
                    jdbc.update("UPDATE \"" + table + "\" SET is_deleted=1 WHERE user_id=7");
                }
            }
        }
        for (String table : List.of("task_project", "task", "task_step")) {
            assertTrue(tables.containsKey(table), table);
            jdbc.update("INSERT INTO " + table + "(id,user_id,is_deleted) VALUES(4,7,0)");
        }
        jdbc.execute("CREATE TABLE household_item (id BIGINT, user_id BIGINT, is_deleted SMALLINT)");
        jdbc.update("INSERT INTO household_item VALUES(1,7,1),(2,8,0),(3,NULL,0),(4,7,0)");
        tables.put("household_item", List.of("id", "user_id", "is_deleted"));
        for (String table : List.of(
                "user_achievement",
                "achievement_day",
                "user_tag",
                "wardrobe_outfit",
                "wardrobe_outfit_item",
                "daily_status_record",
                "daily_status_option")) {
            jdbc.execute("CREATE TABLE " + table + " (id BIGINT, user_id BIGINT, is_deleted SMALLINT)");
            jdbc.update("INSERT INTO " + table + " VALUES(1,7,1),(2,8,0),(3,NULL,0),(4,7,0)");
            tables.put(table, List.of("id", "user_id", "is_deleted"));
        }
        jdbc.execute("CREATE TABLE password_vault_key (user_id BIGINT PRIMARY KEY, wrapped_key VARCHAR(188))");
        jdbc.update("INSERT INTO password_vault_key VALUES (7,'fixture-a'), (8,'fixture-b')");
        jdbc.execute("CREATE TABLE username_change_log (id BIGINT, user_id BIGINT, create_user BIGINT)");
        jdbc.update("INSERT INTO username_change_log VALUES (1,7,7),(2,7,8),(3,8,7)");
        jdbc.update(
                "INSERT INTO sys_user(id,username,email,is_deleted,erasure_requested_at) VALUES(7,'fixture','fixture@example.test',0,?)",
                LocalDateTime.now());
        jdbc.update(
                "INSERT INTO attachment(id,user_id,create_user,biz_type) VALUES(11,7,7,'avatar'),(12,8,8,'avatar'),(13,NULL,7,'bank_card_template_face')");
        var config = new Configuration(new Environment("fixture", new JdbcTransactionFactory(), source));
        config.setMapUnderscoreToCamelCase(true);
        config.addMapper(AccountErasureMapper.class);
        try (var session = new SqlSessionFactoryBuilder().build(config).openSession(true)) {
            var mapper = session.getMapper(AccountErasureMapper.class);
            var now = LocalDateTime.now();
            assertEquals(1, mapper.request(7, now, now.plusMinutes(5)));
            assertEquals(List.of(), mapper.pending(now));
            assertEquals(List.of(7L), mapper.pending(now.plusMinutes(6)));
            jdbc.update("UPDATE notification_delivery SET status='PENDING', payload_ciphertext='fixture'");
            jdbc.execute("ALTER TABLE notification_delivery ALTER COLUMN payload_ciphertext SET NOT NULL");
            assertEquals(1, mapper.cancelNotifications(7));
            assertEquals(
                    "",
                    jdbc.queryForObject(
                            "SELECT payload_ciphertext FROM notification_delivery WHERE user_id=7", String.class));
            // 账号 8 曾使用同名登录账号。只清理账号 7 和注销前未关联用户 ID 的同名登录尝试。
            jdbc.update("UPDATE login_log SET username='fixture', created_at=? WHERE user_id=8", now.minusDays(1));
            jdbc.update("INSERT INTO login_log(id, username, created_at) VALUES(4,'fixture',?)", now.minusMinutes(1));
            mapper.purgePersonalRecords(7, "fixture@example.test");
            assertEquals(List.of(8L), jdbc.queryForList("SELECT user_id FROM password_vault_key", Long.class));
            assertEquals(List.of(3L), jdbc.queryForList("SELECT id FROM username_change_log", Long.class));
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM login_log WHERE id=4", Integer.class));
            for (var table : tables.entrySet()) {
                if (table.getValue().contains("user_id")) {
                    assertEquals(
                            0L,
                            jdbc.queryForObject(
                                    "SELECT COUNT(*) FROM \"" + table.getKey() + "\" WHERE user_id=7", Long.class),
                            table.getKey());
                    assertEquals(
                            1L,
                            jdbc.queryForObject(
                                    "SELECT COUNT(*) FROM \"" + table.getKey() + "\" WHERE user_id=8", Long.class),
                            table.getKey());
                    assertEquals(
                            1L,
                            jdbc.queryForObject(
                                    "SELECT COUNT(*) FROM \"" + table.getKey() + "\" WHERE user_id IS NULL",
                                    Long.class),
                            table.getKey());
                }
            }
            assertEquals(2L, jdbc.queryForObject("SELECT COUNT(*) FROM attachment", Long.class));
            assertEquals(1, mapper.finish(7));
        }
    }
}
