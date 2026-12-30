package top.aiolife.migration;

import java.sql.DriverManager;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static top.aiolife.migration.SchemaSnapshot.rows;

class ToolMembershipMigrationIT {
    @Test
    void 工具平台升级仅补缺并保留已有配置和删除状态() throws Exception {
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
            config.target("20261229.04").load().migrate();
            try (var connection = DriverManager.getConnection(url, "postgres", password);
                    var sql = connection.createStatement()) {
                sql.execute("""
                        INSERT INTO membership_provider (id,name,code,category,icon_key,is_enabled,is_deleted) VALUES
                          (81,'Typora','custom_editor','other',NULL,0,0),
                          (82,'自用清单','dida365','study','weread',1,0),
                          (83,'Obsidian','custom_notes','other',NULL,1,1)
                        """);
                var upgrade = config.target("20261229.05").load();
                assertEquals(1, upgrade.migrate().migrationsExecuted);
                assertEquals(0, upgrade.migrate().migrationsExecuted);
                assertEquals(
                        List.of(
                                List.of("81", "Typora", "custom_editor", "other", "typora", "0", "0"),
                                List.of("82", "自用清单", "dida365", "study", "weread", "1", "0"),
                                List.of("83", "Obsidian", "custom_notes", "other", "", "1", "1"),
                                List.of("195052", "Notion", "notion", "tool", "notion", "1", "0")),
                        rows(connection, """
                        SELECT id,name,code,category,COALESCE(icon_key,''),is_enabled,is_deleted
                        FROM membership_provider
                        WHERE id IN (81,82,83) OR code IN ('typora','dida365','obsidian','notion')
                        ORDER BY id
                        """));
            }
        }
    }
}
