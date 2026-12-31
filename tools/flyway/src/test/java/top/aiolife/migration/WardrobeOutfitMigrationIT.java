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

class WardrobeOutfitMigrationIT {
    @Test
    void 升级保留同类衣物且仅约束同一件的有效关联() throws Exception {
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
            config.target("20261223.05").load().migrate();
            try (var connection = DriverManager.getConnection(url, "postgres", password);
                    var sql = connection.createStatement()) {
                sql.execute(
                        "INSERT INTO wardrobe_item(id,user_id,name,category_id) VALUES (101,8,'银戒指',261219040000001206),(102,8,'金戒指',261219040000001206)");
                String query = "SELECT * FROM wardrobe_item ORDER BY id";
                var before = rows(connection, query);
                var upgrade = config.target("20261223.06").load();
                assertEquals(1, upgrade.migrate().migrationsExecuted);
                assertEquals(0, upgrade.migrate().migrationsExecuted);
                assertEquals(before, rows(connection, query));
                sql.execute("INSERT INTO wardrobe_outfit(id,user_id,name) VALUES (11,8,'通勤')");
                assertThrows(SQLException.class, () -> sql.execute("UPDATE wardrobe_outfit SET season='[\"雨季\"]'"));
                assertThrows(SQLException.class, () -> sql.execute("UPDATE wardrobe_outfit SET scene='其他'"));
                String insert = """
                        INSERT INTO wardrobe_outfit_item (id,user_id,outfit_id,item_id,sort_order,flat_layout,wear_layout)
                        SELECT %d,8,11,%d,0,v,v FROM
                        (SELECT '{"x":50,"y":50,"w":20,"h":20,"r":0,"z":1,"manual":false}'::jsonb v) layout
                        """;
                sql.execute(insert.formatted(1, 101));
                sql.execute(insert.formatted(2, 102));
                assertThrows(SQLException.class, () -> sql.execute(insert.formatted(3, 101)));
                assertThrows(SQLException.class, () -> sql.execute("UPDATE wardrobe_outfit_item SET wear_layout='{}'"));
                sql.execute("UPDATE wardrobe_outfit_item SET is_deleted=1 WHERE id=1");
                sql.execute(insert.formatted(3, 101));
                assertEquals(
                        List.of(List.of("2")),
                        rows(connection, "SELECT count(*) FROM wardrobe_outfit_item WHERE is_deleted=0"));

                config.target("20261224.02").load().migrate();
                sql.execute("INSERT INTO wardrobe_outfit(id,user_id,name) VALUES (12,8,'未命名搭配')");
                var saved = rows(connection, "SELECT * FROM wardrobe_outfit WHERE id=11");
                var pieces = rows(connection, "SELECT * FROM wardrobe_outfit_item ORDER BY id");
                var optionalName = config.target("20261225.01").load();
                assertEquals(1, optionalName.migrate().migrationsExecuted);
                assertEquals(saved, rows(connection, "SELECT * FROM wardrobe_outfit WHERE id=11"));
                assertEquals(pieces, rows(connection, "SELECT * FROM wardrobe_outfit_item ORDER BY id"));
                sql.execute("INSERT INTO wardrobe_outfit(id,user_id) VALUES (13,8)");
                sql.execute("UPDATE wardrobe_outfit SET name=NULL WHERE id=11");
                assertEquals(
                        List.of(List.of("3")),
                        rows(connection, "SELECT count(*) FROM wardrobe_outfit WHERE name IS NULL"));
                sql.execute("UPDATE wardrobe_outfit SET scene='通勤,约会' WHERE id=11");
                sql.execute("UPDATE wardrobe_outfit SET scene='夜跑', is_deleted=1 WHERE id=12");
                var multiple = config.target("20261225.02").load();
                assertEquals(1, multiple.migrate().migrationsExecuted);
                assertEquals(0, multiple.migrate().migrationsExecuted);
                assertEquals(List.of(List.of("3")), rows(connection, """
                        SELECT count(*) FROM wardrobe_outfit WHERE (id=11 AND scene='["通勤,约会"]')
                          OR (id=12 AND scene='["夜跑"]' AND is_deleted=1) OR (id=13 AND scene IS NULL)
                        """));
                assertEquals(pieces, rows(connection, "SELECT * FROM wardrobe_outfit_item ORDER BY id"));
                sql.execute("UPDATE wardrobe_outfit SET scene='[\"通勤\",\"旅行\"]' WHERE id=11");
                for (String invalid : List.of(
                        "[]",
                        "[null]",
                        "[1]",
                        "[[]]",
                        "\"通勤\"",
                        "[\"\"]",
                        "[\"全部\"]",
                        "[\"通勤\",\"其他\"]",
                        "[\" 旅行\"]",
                        "[\"" + "衣".repeat(51) + "\"]")) {
                    assertThrows(
                            SQLException.class,
                            () -> sql.execute("UPDATE wardrobe_outfit SET scene='" + invalid + "' WHERE id=11"),
                            invalid);
                }
                assertEquals(
                        "23502",
                        assertThrows(
                                        SQLException.class,
                                        () -> sql.execute("INSERT INTO wardrobe_item(id,user_id) VALUES (103,8)"))
                                .getSQLState());

                config.target("20261230.03").load().migrate();
                String outfits = "SELECT to_jsonb(o) - 'sort_order' FROM wardrobe_outfit o ORDER BY id";
                var original = rows(connection, outfits);
                var order = config.target("20261231.01").load();
                assertEquals(1, order.migrate().migrationsExecuted);
                assertEquals(0, order.migrate().migrationsExecuted);
                assertEquals(original, rows(connection, outfits));
                assertEquals(pieces, rows(connection, "SELECT * FROM wardrobe_outfit_item ORDER BY id"));
                sql.execute("INSERT INTO wardrobe_outfit(id,user_id) VALUES (14,8)");
                assertEquals(
                        List.of(List.of("4")),
                        rows(connection, "SELECT count(*) FROM wardrobe_outfit WHERE sort_order=0"));
                assertEquals(
                        "23514",
                        assertThrows(SQLException.class, () -> sql.execute("UPDATE wardrobe_outfit SET sort_order=-1"))
                                .getSQLState());
            }
        }
    }
}
