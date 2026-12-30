package top.aiolife.migration;

import java.sql.DriverManager;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static top.aiolife.migration.SchemaSnapshot.rows;

class RemoveFeishuNotificationsMigrationIT {
    @Test
    void 仅清理飞书渠道且存在依赖时整体回滚() throws Exception {
        String password = UUID.randomUUID().toString();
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
            config.target("20261226.03").load().migrate();
            try (var connection = DriverManager.getConnection(url, "postgres", password);
                    var sql = connection.createStatement()) {
                sql.execute("""
                        INSERT INTO notification_channel_config(id,user_id,channel,is_enabled,app_id,app_secret_ciphertext)
                          VALUES (1,7,'FEISHU',1,'fixture','fixture');
                        INSERT INTO notification_preference(id,user_id,biz_type,channel,is_enabled)
                          VALUES (1,7,'HOME_CARD_REMINDER','FEISHU',1),(2,7,'HOME_CARD_REMINDER','WECHAT_MINI',1),
                                 (3,7,'FEEDBACK_ADMIN','STATION',0),(4,7,'HOME_CARD_REMINDER','EMAIL',0);
                        INSERT INTO notification_delivery(id,user_id,biz_type,channel,dedup_key,status,payload_ciphertext)
                          VALUES (1,7,'HOME_CARD_REMINDER','FEISHU','daily','RETRY','x'),
                                 (2,7,'HOME_CARD_REMINDER','WECHAT_MINI','daily','PENDING','y');
                        INSERT INTO sys_scheduled_job(id,job_code,name,cron)
                          VALUES (1,'life.feishu-retry','重试','0 * * * * ?'),(2,'life.wechat-delivery','微信','0 * * * * ?');
                        CREATE VIEW config_dependency AS SELECT id FROM notification_channel_config
                        """);
                var upgrade = config.target("20261228.01").load();
                String relations =
                        "SELECT id FROM query_schema_relation WHERE source_table='notification_channel_config' "
                                + "OR target_table='notification_channel_config'";
                String jobs = "SELECT is_enabled,is_deleted FROM sys_scheduled_job ORDER BY id";
                String preferences = "SELECT channel,is_enabled FROM notification_preference ORDER BY id";
                String deliveries = "SELECT channel,status,payload_ciphertext FROM notification_delivery ORDER BY id";
                assertThrows(FlywayException.class, upgrade::migrate);
                assertEquals(3, rows(connection, relations).size());
                assertEquals(4, rows(connection, preferences).size());
                assertEquals(2, rows(connection, deliveries).size());
                assertEquals(List.of("1", "0"), rows(connection, jobs).getFirst());
                sql.execute("DROP VIEW config_dependency");
                assertEquals(1, upgrade.migrate().migrationsExecuted);
                assertEquals(0, upgrade.migrate().migrationsExecuted);
                assertEquals(
                        List.of(List.of("1")),
                        rows(connection, "SELECT (to_regclass('notification_channel_config') IS NULL)::int"));
                assertEquals(List.of(), rows(connection, relations));
                assertEquals(List.of(List.of("0", "1"), List.of("1", "0")), rows(connection, jobs));
                assertEquals(
                        List.of(List.of("WECHAT_MINI", "1"), List.of("STATION", "0"), List.of("EMAIL", "0")),
                        rows(connection, preferences));
                assertEquals(List.of(List.of("WECHAT_MINI", "PENDING", "y")), rows(connection, deliveries));
            }
        }
    }
}
