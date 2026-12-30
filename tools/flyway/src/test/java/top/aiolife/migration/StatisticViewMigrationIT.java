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

class StatisticViewMigrationIT {
    @Test
    void 周期升级保留手动和查询目标并登记管理员视图() throws Exception {
        String password = "isolated-statistics";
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
            config.target("20261223.02").load().migrate();
            try (var connection = DriverManager.getConnection(url, "postgres", password);
                    var sql = connection.createStatement()) {
                sql.execute("""
                        INSERT INTO goal(id,user_id,title,current_value,progress_mode,progress_query)
                        VALUES(1,7,'手工',10,'manual',NULL),(2,7,'查询',12,'graphql','query Test { value }')
                        """);
                String selected =
                        "SELECT id, title, current_value, progress_mode, progress_query FROM goal ORDER BY id";
                var before = rows(connection, selected);
                var upgrade = config.target("20261223.04").load();
                assertEquals(2, upgrade.migrate().migrationsExecuted);
                assertEquals(0, upgrade.migrate().migrationsExecuted);
                assertEquals(before, rows(connection, selected));
                assertEquals(
                        List.of(List.of("2")),
                        rows(connection, "SELECT COUNT(*) FROM goal WHERE cycle_rule IS NULL AND cycle_log IS NULL"));
                assertEquals(
                        List.of(List.of("7")),
                        rows(connection, "SELECT COUNT(*) FROM statistic_view WHERE enabled=1 AND published=draft"));
                assertEquals(
                        List.of(List.of("admin", "1")),
                        rows(connection, "SELECT roles,visible_clients FROM sys_menu WHERE path='/query/views'"));
                assertThrows(SQLException.class, () -> sql.execute("UPDATE goal SET progress_mode='view' WHERE id=1"));
                assertThrows(
                        SQLException.class,
                        () -> sql.execute("UPDATE statistic_view SET published=NULL WHERE code='time_activity'"));
                assertThrows(
                        SQLException.class,
                        () -> sql.execute(
                                "UPDATE statistic_view SET code='other_view' WHERE code='exercise_activity'"));
                sql.execute("""
                    INSERT INTO goal(id,user_id,type,title,start_date,target_value,progress_mode,cycle_rule)
                    VALUES(3,7,2,'周期','2026-01-01',2,'view','{"interval":1}')
                    """);
                var stored = rows(connection, selected);
                var single = config.target("20261223.05").load();
                assertEquals(1, single.migrate().migrationsExecuted);
                assertEquals(0, single.migrate().migrationsExecuted);
                assertEquals(stored, rows(connection, selected));
                assertThrows(SQLException.class, () -> sql.execute("UPDATE goal SET view_measure='{}' WHERE id=3"));
                assertThrows(SQLException.class, () -> sql.execute("UPDATE goal SET progress_mode='view' WHERE id=1"));
                sql.execute("""
                    UPDATE goal SET progress_mode='view', start_date='2026-01-01', end_date='2026-12-31',
                      target_value=60, target_operator='gt', view_measure='{"view":"time_activity"}' WHERE id=1
                    """);
                assertEquals(
                        List.of(List.of("time_activity", "gt")),
                        rows(
                                connection,
                                "SELECT view_measure->>'view',target_operator FROM goal WHERE id=1 AND cycle_rule IS NULL"));
            }
        }
    }
}
