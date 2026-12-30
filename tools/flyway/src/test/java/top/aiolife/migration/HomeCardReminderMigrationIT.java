package top.aiolife.migration;

import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static top.aiolife.migration.SchemaSnapshot.rows;

class HomeCardReminderMigrationIT {
    @Test
    void 已有卡片保留顺序且不自动订阅并停止旧投递() throws Exception {
        String password = "isolated-home";
        try (var db = new GenericContainer<>("postgres:18-alpine")
                .withEnv("POSTGRES_PASSWORD", password)
                .withExposedPorts(5432)
                .waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*\\n", 2))) {
            db.start();
            String url = "jdbc:postgresql://" + db.getHost() + ":" + db.getMappedPort(5432) + "/postgres";
            var config = Flyway.configure()
                    .locations("filesystem:" + MigrationProject.root().resolve("sql/migrations"))
                    .validateMigrationNaming(true)
                    .placeholderReplacement(false)
                    .callbacks(new MigrationGuard())
                    .dataSource(url, "postgres", password);
            config.target("20261220.03").load().migrate();
            try (var connection = DriverManager.getConnection(url, "postgres", password);
                    var sql = connection.createStatement()) {
                sql.execute("""
                        INSERT INTO user_home_card_preference(id,user_id,card_key,sort_order)
                          VALUES(1,7,'overview.leetcode',3);
                        INSERT INTO notification_preference(id,user_id,biz_type,channel)
                          VALUES(1,7,'LEETCODE_REMINDER','EMAIL'),(2,7,'FEEDBACK_REPLY','EMAIL');
                        INSERT INTO sys_scheduled_job(id,job_code,name,cron)
                          VALUES(1,'leetcode.check','旧提醒','0 30 23 * * ?'),(2,'leetcode.daily-question','旧题目','0 0 7 * * ?');
                        INSERT INTO notification_delivery(id,user_id,biz_type,channel,dedup_key,status,payload_ciphertext)
                          VALUES(1,7,'LEETCODE_DAILY','FEISHU','old','RETRY','x'),
                                (2,7,'LEETCODE_REMINDER','WECHAT_MINI','sent','SUCCESS','x')
                        """);
                var upgrade = config.target("20261220.04").load();
                assertEquals(1, upgrade.migrate().migrationsExecuted);
                assertEquals(0, upgrade.migrate().migrationsExecuted);
                assertEquals(
                        List.of(List.of("3", "1", "0")),
                        rows(
                                connection,
                                "SELECT sort_order,is_enabled,is_reminder_enabled FROM user_home_card_preference WHERE id=1"));
                assertThrows(
                        SQLException.class,
                        () -> sql.execute("UPDATE user_home_card_preference SET is_reminder_enabled=2"));
                assertEquals(
                        List.of(List.of("FEEDBACK_REPLY")),
                        rows(
                                connection,
                                "SELECT biz_type FROM notification_preference WHERE user_id=7 AND is_deleted=0"));
                assertEquals(
                        List.of(List.of("0")),
                        rows(connection, "SELECT count(*) FROM sys_scheduled_job WHERE id IN (1,2) AND is_deleted=0"));
                assertEquals(
                        List.of(List.of("FAILED"), List.of("SUCCESS")),
                        rows(connection, "SELECT status FROM notification_delivery WHERE user_id=7 ORDER BY id"));
            }
        }
    }
}
