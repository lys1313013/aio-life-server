package top.aiolife.migration;

import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static top.aiolife.migration.SchemaSnapshot.rows;

class ItemOrderMigrationIT {
    @Test
    void 四类已有记录升级后保留原值且排序号默认为零并拒绝负数() throws Exception {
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
            config.target("20261229.02").load().migrate();
            try (var connection = DriverManager.getConnection(url, "postgres", password);
                    var sql = connection.createStatement()) {
                sql.execute("INSERT INTO device(id,user_id,name,is_pinned) VALUES (1,8,'设备',1)");
                sql.execute("INSERT INTO wardrobe_item(id,user_id,name) VALUES (2,8,'外套')");
                sql.execute(
                        "INSERT INTO membership_record(id,user_id,name,expiry_date) VALUES (3,8,'订阅','2027-01-01')");
                sql.execute("INSERT INTO household_item(id,user_id,name,status) VALUES (4,8,'纸巾',0)");
                String existing = """
                        SELECT to_jsonb(d) - 'sort_order' FROM device d
                        UNION ALL SELECT to_jsonb(w) - 'sort_order' FROM wardrobe_item w
                        UNION ALL SELECT to_jsonb(m) - 'sort_order' FROM membership_record m
                        UNION ALL SELECT to_jsonb(h) - 'sort_order' FROM household_item h ORDER BY 1
                        """;
                var before = rows(connection, existing);
                var upgrade = config.target("20261229.03").load();
                assertEquals(1, upgrade.migrate().migrationsExecuted);
                assertEquals(0, upgrade.migrate().migrationsExecuted);
                assertEquals(before, rows(connection, existing));
                for (var table : new String[] {"device", "wardrobe_item", "membership_record", "household_item"}) {
                    assertEquals(
                            "0",
                            rows(connection, "SELECT sort_order FROM " + table)
                                    .getFirst()
                                    .getFirst());
                    assertEquals(
                            "23514",
                            assertThrows(
                                            SQLException.class,
                                            () -> sql.execute("UPDATE " + table + " SET sort_order = -1"))
                                    .getSQLState());
                }
            }
        }
    }
}
