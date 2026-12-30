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

class MenuSearchKeywordsMigrationIT {
    @Test
    void 升级仅初始化有效菜单的搜索词并保留原有配置() throws Exception {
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
            config.target("20261229.01").load().migrate();
            try (var connection = DriverManager.getConnection(url, "postgres", password);
                    var sql = connection.createStatement()) {
                sql.execute("UPDATE sys_menu SET is_deleted=1 WHERE path='/record/read'");
                sql.execute("UPDATE sys_menu SET name='Custom' WHERE path='/finance/expense'");
                String existing = "SELECT to_jsonb(m) - 'search_keywords' FROM sys_menu m ORDER BY id";
                var before = rows(connection, existing);
                var upgrade = config.target("20261229.02").load();
                assertEquals(1, upgrade.migrate().migrationsExecuted);
                assertEquals(0, upgrade.migrate().migrationsExecuted);
                assertEquals(before, rows(connection, existing));
                assertEquals(
                        "3",
                        rows(connection, "SELECT count(*) FROM sys_menu WHERE search_keywords ? '记账'")
                                .getFirst()
                                .getFirst());
                assertEquals(
                        "[]",
                        rows(connection, "SELECT search_keywords FROM sys_menu WHERE path='/record/read'")
                                .getFirst()
                                .getFirst());
                for (String invalid : new String[] {"{}", "[1]", "[null]"}) {
                    assertEquals(
                            "23514",
                            assertThrows(
                                            SQLException.class,
                                            () -> sql.execute("UPDATE sys_menu SET search_keywords='" + invalid + "'"))
                                    .getSQLState());
                }
            }
        }
    }
}
