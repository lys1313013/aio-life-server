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

class LifetimeMembershipMigrationIT {
    @Test
    void 升级保留原订阅且只有终生订阅允许无到期日() throws Exception {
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
            config.target("20261228.01").load().migrate();
            try (var connection = DriverManager.getConnection(url, "postgres", password);
                    var sql = connection.createStatement()) {
                sql.execute("INSERT INTO membership_record(id,user_id,name,expiry_date,monthly_amount,auto_renew) "
                        + "VALUES (1,8,'月付','2027-01-01',19.99,1)");
                String existing = "SELECT * FROM membership_record ORDER BY id";
                var before = rows(connection, existing);
                var upgrade = config.target("20261229.01").load();
                assertEquals(1, upgrade.migrate().migrationsExecuted);
                assertEquals(0, upgrade.migrate().migrationsExecuted);
                assertEquals(before, rows(connection, existing));
                assertEquals(
                        1,
                        sql.executeUpdate("INSERT INTO membership_record(id,user_id,name,billing_cycle,price) "
                                + "VALUES (2,8,'终生','lifetime',199)"));
                for (String change : new String[] {
                    "expiry_date=NULL WHERE id=1",
                    "expiry_date=CURRENT_DATE WHERE id=2",
                    "auto_renew=1 WHERE id=2",
                    "monthly_amount=1 WHERE id=2"
                }) {
                    assertEquals(
                            "23514",
                            assertThrows(
                                            SQLException.class,
                                            () -> sql.execute("UPDATE membership_record SET " + change))
                                    .getSQLState());
                }
            }
        }
    }
}
