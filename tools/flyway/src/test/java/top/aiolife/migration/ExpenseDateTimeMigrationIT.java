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

class ExpenseDateTimeMigrationIT {
    @Test
    void 拆分日期和可空时刻保留历史零点秒数及统计定义() throws Exception {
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
            config.target("20261229.03").load().migrate();
            try (var connection = DriverManager.getConnection(url, "postgres", password);
                    var sql = connection.createStatement()) {
                sql.execute("""
                        INSERT INTO expense(id,user_id,expense_type_id,pay_type_id,expense_time,bookkeeping_amount,is_deleted)
                        VALUES (81,1,8,1,'2026-12-31 23:59:58',12.34,0),(82,1,8,1,'2027-01-01 00:00:00',50,1);
                        INSERT INTO statistic_view(id,code,draft)
                        VALUES (12,'custom_expense','{"code":"custom_expense","source":"expense","dateField":"expenseTime","name":"自定"}')
                        """);
                var before = rows(connection, "SELECT to_jsonb(e) FROM expense e ORDER BY id");
                var upgrade = config.target("20261229.04").load();
                assertEquals(1, upgrade.migrate().migrationsExecuted);
                assertEquals(0, upgrade.migrate().migrationsExecuted);
                assertEquals(before, rows(connection, """
                        SELECT (to_jsonb(e) - 'expense_date') || jsonb_build_object('expense_time',expense_date + expense_time)
                        FROM expense e ORDER BY id
                        """));
                assertEquals(List.of(List.of("expenseDate", "expenseDate")), rows(connection, """
                        SELECT draft->>'dateField',published->>'dateField' FROM statistic_view WHERE code='expense_flow'
                        """));
                assertEquals(List.of(List.of("expenseDate", "自定")), rows(connection, """
                        SELECT draft->>'dateField',draft->>'name' FROM statistic_view WHERE id=12 AND published IS NULL
                        """));
                sql.execute("""
                        INSERT INTO expense(id,user_id,expense_type_id,pay_type_id,expense_date,bookkeeping_amount)
                        VALUES (83,1,8,1,'2026-12-31',9)
                        """);
                assertEquals(
                        List.of(List.of("83")), rows(connection, "SELECT id FROM expense WHERE expense_time IS NULL"));
                assertEquals(
                        "23502",
                        assertThrows(
                                        SQLException.class,
                                        () -> sql.execute("UPDATE expense SET expense_date=NULL WHERE id=83"))
                                .getSQLState());
                assertEquals(
                        "23514",
                        assertThrows(
                                        SQLException.class,
                                        () -> sql.execute("UPDATE expense SET expense_time='24:00:00' WHERE id=83"))
                                .getSQLState());
            }
        }
    }
}
