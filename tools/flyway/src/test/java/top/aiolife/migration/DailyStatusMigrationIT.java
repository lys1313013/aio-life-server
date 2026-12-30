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

class DailyStatusMigrationIT {
    @Test
    void 升级保留原记录并按用户约束日期与历史文字() throws Exception {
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
            config.target("20261226.02").load().migrate();
            try (var connection = DriverManager.getConnection(url, "postgres", password);
                    var sql = connection.createStatement()) {
                sql.execute("INSERT INTO household_item(id,user_id,name,status,purchase_price) VALUES (1,8,'毛巾',0,0)");
                String existing = "SELECT * FROM household_item ORDER BY id";
                var before = rows(connection, existing);
                var upgrade = config.target("20261226.03").load();
                assertEquals(1, upgrade.migrate().migrationsExecuted);
                assertEquals(0, upgrade.migrate().migrationsExecuted);
                assertEquals(before, rows(connection, existing));
                assertEquals(
                        1,
                        rows(
                                        connection,
                                        "SELECT id FROM sys_menu WHERE path='/record/daily-status' "
                                                + "AND component='my-hub/daily-status/index' AND parent_id=1500 AND visible_clients=3")
                                .size());
                for (String kind : new String[] {"record", "option"}) {
                    String table = "daily_status_" + kind;
                    assertEquals(0, rows(connection, "SELECT id FROM " + table).size());
                    String date = kind.equals("record") ? "status_date" : "last_used_time";
                    String insert = "INSERT INTO " + table + "(id,user_id,status_text,create_user,update_user," + date
                            + ") VALUES ";
                    sql.execute(insert + "(1,8,'出差',8,8,CURRENT_DATE),(2,9,'出差',9,9,CURRENT_DATE)");
                    String duplicate = insert + "(3,8,'出差',8,8,CURRENT_DATE)";
                    assertEquals(
                            "23505",
                            assertThrows(SQLException.class, () -> sql.execute(duplicate))
                                    .getSQLState());
                    assertEquals(
                            "23514",
                            assertThrows(
                                            SQLException.class,
                                            () -> sql.execute(insert + "(4,10,' ',10,10,CURRENT_DATE)"))
                                    .getSQLState());
                    sql.execute("UPDATE " + table + " SET is_deleted=1 WHERE id=1");
                    assertEquals(1, sql.executeUpdate(duplicate));
                }
            }
        }
    }
}
