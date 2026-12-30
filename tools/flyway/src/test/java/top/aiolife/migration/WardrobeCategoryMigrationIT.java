package top.aiolife.migration;

import java.nio.file.Files;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static top.aiolife.migration.SchemaSnapshot.rows;

/** 同一隔离容器内分别核对标准目录和已由管理员维护的目录。 */
class WardrobeCategoryMigrationIT {
    private static final String FIXTURE_PASSWORD = "isolated-wardrobe";
    private static final String CATEGORIES = "SELECT * FROM wardrobe_category ORDER BY id";

    @Test
    void 衣橱预设补缺保留已有数据且冲突整笔回滚() throws Exception {
        try (var container = new GenericContainer<>("postgres:18-alpine")
                .withEnv("POSTGRES_PASSWORD", FIXTURE_PASSWORD)
                .withEnv("POSTGRES_DB", "fixture")
                .withExposedPorts(5432)
                .waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*\\n", 2))
                .withStartupTimeout(Duration.ofMinutes(2))) {
            container.start();
            String base = "jdbc:postgresql://" + container.getHost() + ":" + container.getMappedPort(5432) + "/";
            var config = Flyway.configure()
                    .locations("filesystem:" + MigrationProject.root().resolve("sql/migrations"))
                    .validateMigrationNaming(true)
                    .placeholderReplacement(false)
                    .callbacks(new MigrationGuard());
            config.dataSource(base + "postgres", "postgres", FIXTURE_PASSWORD)
                    .target("20261219.04")
                    .load()
                    .migrate();
            try (var clean = DriverManager.getConnection(base + "postgres", "postgres", FIXTURE_PASSWORD)) {
                checkStandardTree(clean);
            }

            String url = base + "fixture";
            config.dataSource(url, "postgres", FIXTURE_PASSWORD)
                    .target("20261219.03")
                    .load()
                    .migrate();
            var upgrade = config.target("20261219.04").load();
            try (var connection = DriverManager.getConnection(url, "postgres", FIXTURE_PASSWORD);
                    var statement = connection.createStatement()) {
                statement.execute("""
                        INSERT INTO wardrobe_category(id,name,icon,parent_id,sort_order,user_id,is_deleted) VALUES
                          (6,'套装',NULL,NULL,6,NULL,0), (601,'连衣裙','custom',6,99,NULL,0),
                          (77,'家居服','custom',NULL,17,NULL,0), (78,'睡衣',NULL,77,18,NULL,0),
                          (8,'训练服',NULL,NULL,8,NULL,0), (81,'首饰',NULL,NULL,9,NULL,1),
                          (82,'腰带',NULL,4,30,NULL,1), (83,'POLO衫',NULL,1,40,NULL,0),
                          (84,'袜子',NULL,NULL,10,NULL,0), (85,' 袜子 ',NULL,NULL,11,NULL,0),
                          (261219040000000509,'旧马甲',NULL,4,31,NULL,0),
                          (91,'包袋',NULL,NULL,1,7,0), (92,'双肩包',NULL,91,1,7,0), (93,'短裤',NULL,2,2,7,0)
                        """);
                statement.execute("""
                        INSERT INTO wardrobe_item(id,user_id,name,category_id) VALUES
                          (1,7,'已有衣物',601), (2,7,'个人衣物',93)
                        """);
                statement.execute("CREATE TEMP TABLE original AS TABLE wardrobe_category");
                var items = rows(connection, "SELECT * FROM wardrobe_item ORDER BY id");
                // 子项主键冲突时，先前补入的一级分类也必须回滚。
                statement.execute("INSERT INTO wardrobe_category(id,name,user_id) VALUES(261219040000001309,'占用',7)");
                var before = rows(connection, CATEGORIES);
                var failure = assertThrows(FlywayException.class, upgrade::migrate);
                assertTrue(failure.getMessage().contains("23505"), failure::getMessage);
                assertEquals(before, rows(connection, CATEGORIES));
                statement.execute("DELETE FROM wardrobe_category WHERE id=261219040000001309");
                assertEquals(1, upgrade.migrate().migrationsExecuted);
                assertEquals(0, upgrade.migrate().migrationsExecuted);
                upgrade.validate();
                assertTrue(rows(connection, "TABLE original EXCEPT TABLE wardrobe_category")
                        .isEmpty());
                assertEquals(items, rows(connection, "SELECT * FROM wardrobe_item ORDER BY id"));
                assertEquals(List.of(List.of("77", "睡衣"), List.of("77", "睡裤")), rows(connection, """
                        SELECT parent_id,name FROM wardrobe_category WHERE name IN ('睡衣','睡裤') ORDER BY id
                        """));
                assertTrue(rows(connection, """
                        SELECT id FROM wardrobe_category WHERE is_deleted=0 AND
                          (name IN ('运动装','首饰','腰带','Polo衫','外穿马甲','短袜') OR parent_id IN (8,81,84,85)
                            OR id IN (7,701,261219040000001000))
                        """).isEmpty());
                assertEquals(List.of(List.of("2", "1"), List.of("91", "1")), rows(connection, """
                        SELECT parent_id, COUNT(*) FROM wardrobe_category WHERE user_id=7 AND parent_id IS NOT NULL
                        GROUP BY parent_id ORDER BY parent_id
                        """));
                assertEquals(List.of(List.of("下装", "短裤"), List.of("包袋", "双肩包")), rows(connection, """
                        SELECT p.name,c.name FROM wardrobe_category c JOIN wardrobe_category p ON p.id=c.parent_id
                        WHERE p.user_id IS NULL AND c.user_id IS NULL AND c.name IN ('短裤','双肩包') ORDER BY p.id
                        """));
                var after = rows(connection, CATEGORIES);
                connection.setAutoCommit(false);
                statement.execute(Files.readString(MigrationProject.root()
                        .resolve("sql/migrations/V20261219_04__expand_wardrobe_categories.sql")));
                assertEquals(after, rows(connection, CATEGORIES));
                connection.rollback();
            }
        }
    }

    private static void checkStandardTree(Connection connection) throws SQLException {
        assertEquals(List.of(List.of("13", "140", "153")), rows(connection, """
                SELECT COUNT(*) FILTER (WHERE parent_id IS NULL), COUNT(parent_id), COUNT(DISTINCT LOWER(BTRIM(name)))
                FROM wardrobe_category WHERE user_id IS NULL AND is_deleted=0
                """));
        assertTrue(rows(connection, """
                SELECT c.id FROM wardrobe_category c LEFT JOIN wardrobe_category p ON c.parent_id=p.id
                WHERE c.parent_id IS NOT NULL AND (p.id IS NULL OR p.parent_id IS NOT NULL OR p.user_id IS NOT NULL
                  OR p.is_deleted<>0 OR c.user_id IS NOT NULL OR c.is_deleted<>0)
                """).isEmpty());
        assertTrue(rows(connection, """
                SELECT parent_id FROM wardrobe_category GROUP BY parent_id
                HAVING MIN(sort_order)<>1 OR MAX(sort_order)<>COUNT(*) OR COUNT(DISTINCT sort_order)<>COUNT(*)
                """).isEmpty());
        assertEquals(
                List.of(
                        "上衣12", "下装12", "鞋子15", "配饰12", "外套13", "套装6", "家居服8", "运动装14", "内衣9", "袜子9", "包袋12", "首饰9",
                        "特色服饰9"),
                rows(connection, """
                        SELECT p.name || COUNT(*) FROM wardrobe_category p JOIN wardrobe_category c ON c.parent_id=p.id
                        GROUP BY p.id ORDER BY p.sort_order
                        """).stream().map(List::getFirst).toList());
    }
}
