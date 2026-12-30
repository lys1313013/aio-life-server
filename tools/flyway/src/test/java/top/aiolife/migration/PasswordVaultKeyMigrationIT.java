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

class PasswordVaultKeyMigrationIT {
    @Test
    void 升级保留密码和已删除备注并约束封装格式() throws Exception {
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
            config.target("20261223.06").load().migrate();
            try (var connection = DriverManager.getConnection(url, "postgres", password);
                    var sql = connection.createStatement()) {
                sql.execute("INSERT INTO password_vault(id,user_id,title,salt,password,remark,is_deleted) "
                        + "VALUES (1,8,'a','s','p','r',0),(2,8,'b','s2','p2','r2',1)");
                String query = "SELECT * FROM password_vault ORDER BY id";
                var before = rows(connection, query);
                var upgrade = config.target("20261223.07").load();
                assertEquals(1, upgrade.migrate().migrationsExecuted);
                assertEquals(0, upgrade.migrate().migrationsExecuted);
                assertEquals(before, rows(connection, query));
                assertThrows(
                        SQLException.class, () -> sql.execute("INSERT INTO password_vault_key VALUES (8,'invalid')"));
                sql.execute("INSERT INTO password_vault_key VALUES (8,'k1.'||repeat('a',64)||'.'||repeat('b',120))");
            }
        }
    }
}
