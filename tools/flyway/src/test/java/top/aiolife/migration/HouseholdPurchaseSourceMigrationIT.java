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

class HouseholdPurchaseSourceMigrationIT {
    @Test
    void 升级保留手工用品且仅有效订单明细件去重() throws Exception {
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
            config.target("20261223.07").load().migrate();
            try (var connection = DriverManager.getConnection(url, "postgres", password);
                    var sql = connection.createStatement()) {
                sql.execute("INSERT INTO household_item(id,user_id,name,status,purchase_price,is_deleted) "
                        + "VALUES (1,8,'毛巾',0,0,0),(2,8,'洗手液',1,10.50,1)");
                String query =
                        "SELECT id,user_id,name,status,purchase_price,is_deleted FROM household_item ORDER BY id";
                var before = rows(connection, query);
                var upgrade = config.target("20261224.01").load();
                assertEquals(1, upgrade.migrate().migrationsExecuted);
                assertEquals(0, upgrade.migrate().migrationsExecuted);
                assertEquals(before, rows(connection, query));
                assertEquals(
                        2,
                        rows(
                                        connection,
                                        "SELECT id FROM household_item WHERE source_platform IS NULL "
                                                + "AND source_order_id IS NULL AND source_product_id IS NULL AND source_item_id IS NULL "
                                                + "AND source_unit_index IS NULL")
                                .size());
                String insert = "INSERT INTO household_item(id,user_id,name,status,source_platform,source_order_id,"
                        + "source_product_id,source_item_id,source_unit_index) VALUES ";
                sql.execute(insert + "(3,8,'牙刷',0,'jd','A','1','line',1),(4,8,'牙刷',0,'jd','A','1','line',2),"
                        + "(5,9,'牙刷',0,'jd','A','1','line',1),(6,8,'牙刷',0,'taobao',NULL,'1',NULL,NULL),"
                        + "(7,8,'牙刷',0,'taobao',NULL,'1',NULL,NULL)");
                String duplicate = insert + "(8,8,'牙刷',0,'jd','A','1','line',1)";
                assertEquals(
                        "23505",
                        assertThrows(SQLException.class, () -> sql.execute(duplicate))
                                .getSQLState());
                sql.execute("UPDATE household_item SET is_deleted=1 WHERE id=3");
                assertEquals(1, sql.executeUpdate(duplicate));
            }
        }
    }
}
