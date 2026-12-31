package top.aiolife.migration;

import java.nio.file.Files;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static top.aiolife.migration.SchemaSnapshot.rows;

class ExerciseCategoryIconMigrationIT {
    @Test
    void 运动分类只换指定图标并保留同图项目和个人配置() throws Exception {
        String password = UUID.randomUUID().toString();
        try (var db = new GenericContainer<>("postgres:18-alpine")
                .withEnv("POSTGRES_PASSWORD", password)
                .withExposedPorts(5432)
                .waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*\\n", 2))) {
            db.start();
            String url = "jdbc:postgresql://" + db.getHost() + ":" + db.getMappedPort(5432) + "/postgres";
            try (var connection = DriverManager.getConnection(url, "postgres", password)) {
                verifyIcons(connection, url, "postgres", password);
            }
        }
    }

    static void verifyIcons(Connection connection, String url, String user, String password) throws Exception {
        var migrations = MigrationProject.root().resolve("sql/migrations");
        var config = Flyway.configure()
                .locations("filesystem:" + migrations)
                .validateMigrationNaming(true)
                .placeholderReplacement(false)
                .callbacks(new MigrationGuard())
                .dataSource(url, user, password);
        config.target("20261231.05").load().migrate();
        String script = Files.readString(migrations.resolve("V20270101_01__exercise_category_icons.sql"));
        try (var sql = connection.createStatement()) {
            // 在事务里模拟旧项目 ID、个人覆盖、改过图标、同组重名及软删除，随后恢复标准预设。
            connection.setAutoCommit(false);
            try {
                sql.execute("""
                        UPDATE user_dict_data SET id=91801, icon='', is_enabled=0, sort_order=91
                        WHERE dict_type='exercise_type' AND dict_label='直臂下压';
                        UPDATE user_dict_data SET id=91802, icon='hugeicons:workout-squats'
                        WHERE dict_type='exercise_type' AND dict_label='深蹲';
                        UPDATE user_dict_data SET icon='mdi:star'
                        WHERE dict_type='exercise_type' AND dict_label='健走';
                        UPDATE user_dict_data SET is_deleted=1
                        WHERE dict_type='exercise_type' AND dict_label='匹克球';
                        INSERT INTO user_dict_data (id, user_id, template_id, parent_id, dict_type, dict_label, icon) VALUES
                          (91803, 1, 91802, NULL, 'exercise_type', NULL, 'hugeicons:workout-squats'),
                          (91804, 1, NULL, 261226010000000300, 'exercise_type', '台球', 'mdi:target'),
                          (91805, NULL, NULL, 261226010000000100, 'exercise_type', '台球', 'mdi:target'),
                          (91806, NULL, NULL, 261226010000000300, 'exercise_type', '飞盘', 'mdi:target');
                        CREATE TEMP TABLE original AS TABLE user_dict_data;
                        """);
                assertEquals(39, sql.executeUpdate(script));
                assertEquals(List.of(List.of("svg:exercise-straight-arm-pulldown", "0", "91")), rows(connection, """
                        SELECT icon, is_enabled, sort_order FROM user_dict_data WHERE id=91801
                        """));
                assertEquals(List.of(List.of("svg:exercise-squat")), rows(connection, """
                        SELECT icon FROM user_dict_data WHERE id=91802
                        """));
                assertEquals(List.of(), rows(connection, """
                        SELECT d.id FROM user_dict_data d JOIN original o USING (id)
                        WHERE (d.id BETWEEN 91803 AND 91806 OR d.dict_label IN ('健走','匹克球','飞盘'))
                          AND d.icon IS DISTINCT FROM o.icon
                        """));
                assertEquals(0, sql.executeUpdate(script));
            } finally {
                connection.rollback();
                connection.setAutoCommit(true);
            }

            String fields = "SELECT to_jsonb(d) - 'icon' FROM user_dict_data d ORDER BY id";
            var before = rows(connection, fields);
            sql.execute("CREATE TEMP TABLE original AS TABLE user_dict_data");
            var upgrade = config.target("20270101.01").load();
            assertEquals(1, upgrade.migrate().migrationsExecuted);
            assertEquals(0, upgrade.migrate().migrationsExecuted);
            assertEquals(before, rows(connection, fields));
            assertEquals(List.of(List.of("5", "37", "42")), rows(connection, """
                    SELECT COUNT(*) FILTER (WHERE d.parent_id IS NULL), COUNT(d.parent_id), COUNT(DISTINCT d.icon)
                    FROM user_dict_data d JOIN original o USING (id) WHERE d.icon IS DISTINCT FROM o.icon
                    """));
            assertEquals(List.of(), rows(connection, """
                    SELECT d.dict_label FROM user_dict_data d JOIN original o USING (id)
                    WHERE d.icon IS DISTINCT FROM o.icon AND (d.dict_type IS DISTINCT FROM 'exercise_type'
                      OR d.dict_label NOT IN ('健走','攀岩','爬坡','动感单车','划船机','椭圆机','匹克球','台球','飞盘','广场舞',
                        '普拉提','八段锦','太极拳','拉伸','开合跳','波比跳','高抬腿','登山跑','胸部训练','哑铃卧推','双杠臂屈伸',
                        '背部训练','杠铃划船','哑铃划船','直臂下压','高位下拉','坐姿划船','肩臂训练','绳索面拉','绳索下压',
                        '腿臀训练','弓步蹲','靠墙静蹲','传统硬拉','深蹲','臀桥','提踵','腿举','腿屈伸','腿弯举','腹部与核心','拳击'))
                    """));
            upgrade.validate();
        }
    }
}
