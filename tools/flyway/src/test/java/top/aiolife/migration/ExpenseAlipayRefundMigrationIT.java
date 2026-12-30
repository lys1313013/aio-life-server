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

class ExpenseAlipayRefundMigrationIT {
    @Test
    void 升级不推断历史批次或修改金额_新批次为非空字符串数组() throws Exception {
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
            config.target("20261226.01").load().migrate();
            try (var connection = DriverManager.getConnection(url, "postgres", password);
                    var sql = connection.createStatement()) {
                sql.execute("""
                        INSERT INTO expense(id,user_id,expense_type_id,pay_type_id,expense_time,
                                            transaction_id,transaction_amount,refund_amount,bookkeeping_amount)
                        VALUES (81,1,8,1,now(),'T001',100,30,70),(82,1,8,1,now(),'T002_A',-20,0,-20)
                        """);
                String query =
                        "SELECT id,transaction_id,transaction_amount,refund_amount,bookkeeping_amount FROM expense ORDER BY id";
                var before = rows(connection, query);
                var upgrade = config.target("20261226.02").load();
                assertEquals(1, upgrade.migrate().migrationsExecuted);
                assertEquals(0, upgrade.migrate().migrationsExecuted);
                assertEquals(before, rows(connection, query));
                assertEquals(
                        2,
                        rows(connection, "SELECT id FROM expense WHERE alipay_refund_ids IS NULL")
                                .size());
                assertEquals(1, sql.executeUpdate("""
                        UPDATE expense SET alipay_refund_ids='["T001_A","T001_B"]' WHERE id=81
                        """));
                assertEquals(
                        "23514",
                        assertThrows(
                                        SQLException.class,
                                        () -> sql.executeUpdate(
                                                "UPDATE expense SET alipay_refund_ids='[]' WHERE id=81"))
                                .getSQLState());
                assertEquals(
                        "23514",
                        assertThrows(
                                        SQLException.class,
                                        () -> sql.executeUpdate(
                                                "UPDATE expense SET alipay_refund_ids='[1]' WHERE id=81"))
                                .getSQLState());
            }
        }
    }
}
