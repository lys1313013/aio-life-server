package top.aiolife.migration;

import java.sql.DriverManager;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static top.aiolife.migration.SchemaSnapshot.rows;

class ExerciseTypeMigrationIT {
    @Test
    void 既有运动按原ID归组且保留个人覆盖和时迹引用_冲突回滚后重试() throws Exception {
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
            config.target("20261225.03").load().migrate();
            try (var connection = DriverManager.getConnection(url, "postgres", password);
                    var sql = connection.createStatement()) {
                sql.execute("""
                        INSERT INTO user_dict_data (id, dict_type, dict_label, dict_value, icon, sort_order, is_enabled, extra_data)
                        SELECT 9007199254741000 + n, 'exercise_type', label, 'old', 'mdi:star', 79, 0,
                               '{"measureInMinutes":false,"custom":7}'::jsonb
                        FROM unnest(ARRAY['散步','跑步','爬坡','登山','骑行','游泳','跳绳','椭圆机','羽毛球','乒乓球',
                          '网球','篮球','足球','排球','瑜伽','热身','拉伸','俯卧撑','杠铃卧推','蝴蝶机夹胸','正握引体向上',
                          '反握引体向上','直臂下压','高位下拉','坐姿划船','哑铃推举','哑铃侧平举','绳索面拉','杠铃弯举',
                          '绳索下压','深蹲','马步','腿举','腿屈伸','腿弯举','罗马尼亚硬拉','臀推','平板支撑',
                          '健腹轮','仰卧起坐','反向屈腿卷腹','其他']) WITH ORDINALITY AS t(label, n);
                        INSERT INTO user_dict_data (id, user_id, template_id, dict_type, dict_label) VALUES
                          (51, 1, 9007199254741002, 'exercise_type', '晨跑'), (52, 1, NULL, 'exercise_type', '私教课'),
                          (53, 1, NULL, 'exercise_type', '健走'), (54, NULL, NULL, 'device_type', '跑步'),
                          (261226010000000100, NULL, NULL, 'device_type', '模拟主键冲突');
                        INSERT INTO exercise_record (id, user_id, exercise_type_id, exercise_date, time_record_id)
                          VALUES (75,1,9007199254741002,'2026-11-01',85);
                        """);
                var upgrade = config.target("20261226.01").load();
                assertThrows(FlywayException.class, upgrade::migrate);
                assertEquals(
                        List.of(),
                        rows(
                                connection,
                                "SELECT id FROM user_dict_data WHERE parent_id IS NOT NULL AND dict_type='exercise_type'"));
                sql.execute("DELETE FROM user_dict_data WHERE id = 261226010000000100");
                assertEquals(1, upgrade.migrate().migrationsExecuted);
                assertEquals(0, upgrade.migrate().migrationsExecuted);
                assertEquals(List.of(List.of("12", "81", "39")), rows(connection, """
                        SELECT COUNT(*) FILTER (WHERE parent_id IS NULL), COUNT(parent_id),
                               COUNT(parent_id) FILTER (WHERE dict_value <> 'old')
                        FROM user_dict_data WHERE user_id IS NULL AND dict_type='exercise_type'"""));
                assertEquals(List.of(List.of("12", "81", "39", "22")), rows(connection, """
                        SELECT COUNT(DISTINCT p.id), COUNT(DISTINCT t.dict_label),
                               COUNT(*) FILTER (WHERE t.is_enabled=1),
                               COUNT(*) FILTER (WHERE t.extra_data @> '{"measureInMinutes":true}'::jsonb)
                        FROM user_dict_data t JOIN user_dict_data p ON p.id=t.parent_id
                        WHERE t.user_id IS NULL AND t.dict_type='exercise_type' AND p.dict_type=t.dict_type
                          AND p.user_id IS NULL AND p.parent_id IS NULL AND p.is_enabled=1
                          AND p.is_deleted=0 AND t.is_deleted=0"""));
                assertEquals(List.of(List.of("健走", "走跑与户外")), rows(connection, """
                        SELECT t.dict_label, p.dict_label FROM user_dict_data t JOIN user_dict_data p ON p.id=t.parent_id
                        WHERE t.user_id IS NULL AND t.dict_type='exercise_type'
                          AND t.extra_data @> '{"aliases":["快走"]}'::jsonb"""));
                assertEquals(42, rows(connection, """
                        SELECT id FROM user_dict_data WHERE id BETWEEN 9007199254741001 AND 9007199254741042
                        AND parent_id IS NOT NULL AND is_enabled=0 AND icon='mdi:star' AND sort_order=79
                        AND dict_value='old' AND extra_data @> '{"measureInMinutes":false,"custom":7}'::jsonb""").size());
                assertEquals(List.of(List.of("晨跑", "跑步", "走跑与户外")), rows(connection, """
                        SELECT o.dict_label, t.dict_label, p.dict_label FROM exercise_record e
                        JOIN user_dict_data t ON t.id=e.exercise_type_id JOIN user_dict_data p ON p.id=t.parent_id
                        JOIN user_dict_data o ON o.template_id=t.id AND o.parent_id IS NULL
                        WHERE e.id=75 AND e.time_record_id=85 AND o.id=51"""));
                assertEquals(List.of(List.of("其他运动"), List.of("走跑与户外")), rows(connection, """
                        SELECT p.dict_label FROM user_dict_data t JOIN user_dict_data p ON t.parent_id=p.id
                        WHERE t.id IN (52,53) ORDER BY t.id"""));
                assertEquals(
                        1,
                        rows(connection, "SELECT id FROM user_dict_data WHERE id=54 AND parent_id IS NULL")
                                .size());
            }
        }
    }
}
