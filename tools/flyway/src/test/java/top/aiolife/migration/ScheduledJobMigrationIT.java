package top.aiolife.migration;

import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static top.aiolife.migration.SchemaSnapshot.rows;

class ScheduledJobMigrationIT {
    @Test
    void 升级保留现有任务且拒绝混用调度参数() throws Exception {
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
            config.target("20261225.02").load().migrate();
            try (var connection = DriverManager.getConnection(url, "postgres", password);
                    var sql = connection.createStatement()) {
                sql.execute(
                        "INSERT INTO sys_scheduled_job(id,job_code,name,cron,is_enabled,revision) VALUES (11,'test','测试','0 5 9 * * ?',0,7)");
                var upgrade = config.target("20261225.03").load();
                assertEquals(1, upgrade.migrate().migrationsExecuted);
                assertEquals(0, upgrade.migrate().migrationsExecuted);
                assertEquals(
                        List.of(List.of("CRON", "0 5 9 * * ?", "0", "7")),
                        rows(
                                connection,
                                "SELECT schedule_type,cron,is_enabled,revision FROM sys_scheduled_job WHERE id=11"));
                assertThrows(SQLException.class, () -> sql.execute("UPDATE sys_scheduled_job SET interval_ms=1000"));
                sql.execute(
                        "UPDATE sys_scheduled_job SET schedule_type='FIXED_DELAY',cron=NULL,interval_ms=2000,initial_delay_ms=0");
                assertThrows(SQLException.class, () -> sql.execute("UPDATE sys_scheduled_job SET interval_ms=NULL"));
                assertThrows(SQLException.class, () -> sql.execute("UPDATE sys_scheduled_job SET interval_ms=999"));
                assertThrows(SQLException.class, () -> sql.execute("UPDATE sys_scheduled_job SET initial_delay_ms=-1"));
            }
        }
    }
}
