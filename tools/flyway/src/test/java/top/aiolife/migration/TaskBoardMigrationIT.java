package top.aiolife.migration;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 从上一个正式版本升级，在独立 PostgreSQL 18 校验任务重建的事务边界和字段约束。 */
class TaskBoardMigrationIT {
    @Test
    void 任务重建失败完整回滚且重试只清除旧任务() throws Exception {
        try (var container = new GenericContainer<>("postgres:18-alpine")
                .withEnv("POSTGRES_PASSWORD", "isolated-board")
                .withEnv("POSTGRES_DB", "fixture")
                .withExposedPorts(5432)
                .waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*\\n", 2))
                .withStartupTimeout(Duration.ofMinutes(2))) {
            container.start();
            String url = "jdbc:postgresql://" + container.getHost() + ":" + container.getMappedPort(5432) + "/fixture";
            var config = Flyway.configure()
                    .dataSource(url, "postgres", "isolated-board")
                    .locations("filesystem:" + MigrationProject.root().resolve("sql/migrations"))
                    .validateMigrationNaming(true)
                    .placeholderReplacement(false)
                    .callbacks(new MigrationGuard());
            config.target("20261218.02").load().migrate();
            var upgrade = config.target("20261219.01").load();
            try (var connection = DriverManager.getConnection(url, "postgres", "isolated-board");
                    var statement = connection.createStatement()) {
                statement.execute("INSERT INTO task_column(id,user_id,title,sort_order) VALUES(1,7,'旧列表',0)");
                statement.execute("INSERT INTO task(id,user_id,column_id,content) VALUES(2,7,1,'旧任务')");
                statement.execute("INSERT INTO task_detail(id,user_id,task_id,content) VALUES(3,7,2,'旧明细')");
                statement.execute("INSERT INTO goal(id,user_id,title) VALUES(4,7,'保留目标')");
                // 让最后一批图谱关系写入失败，验证之前执行的 DROP TABLE 也会回滚。
                statement.execute("""
                        INSERT INTO query_schema_relation
                          (id,source_table,target_table,relation_key,display_name,relation_kind,cardinality,column_mapping)
                        VALUES (230000000000000117,'goal','sys_user','probe','探针','owner','N:1',
                                '[{"sourceColumn":"user_id","targetColumn":"id"}]')
                        """);
                var failure = assertThrows(FlywayException.class, upgrade::migrate);
                assertTrue(failure.getMessage().contains("23505"), failure::getMessage);
                assertEquals(List.of(List.of("旧列表", "旧任务", "旧明细")), SchemaSnapshot.rows(connection, """
                        SELECT c.title,t.content,d.content FROM task_column c
                        JOIN task t ON c.id=t.column_id JOIN task_detail d ON t.id=d.task_id
                        """));
                statement.execute("DELETE FROM query_schema_relation WHERE relation_key='probe'");
                assertEquals(1, upgrade.migrate().migrationsExecuted);
                assertEquals(0, upgrade.migrate().migrationsExecuted);
                upgrade.validate();
                assertEquals(
                        "保留目标",
                        SchemaSnapshot.rows(connection, "SELECT title FROM goal WHERE id=4")
                                .getFirst()
                                .getFirst());
                assertTrue(SchemaSnapshot.rows(connection, """
                        SELECT id FROM task_step UNION ALL SELECT id FROM task UNION ALL SELECT id FROM task_project
                        """).isEmpty());
                assertNull(SchemaSnapshot.rows(connection, "SELECT to_regclass('task_column')")
                        .getFirst()
                        .getFirst());
                assertNull(SchemaSnapshot.rows(connection, "SELECT to_regclass('task_detail')")
                        .getFirst()
                        .getFirst());
                checkRelations(connection);
                checkBoard(statement);
            }
        }
    }

    private static void checkRelations(Connection connection) throws SQLException {
        assertTrue(SchemaSnapshot.rows(connection, """
                SELECT id FROM query_schema_relation WHERE source_table IN ('task_column','task_detail')
                OR target_table IN ('task_column','task_detail')
                """).isEmpty());
        assertEquals(
                List.of(
                        List.of("task", "sys_user", "user_id", "N:1"),
                        List.of("task", "task_project", "project_id", "N:0..1"),
                        List.of("task_project", "sys_user", "user_id", "N:1"),
                        List.of("task_step", "sys_user", "user_id", "N:1"),
                        List.of("task_step", "task", "task_id", "N:1")),
                SchemaSnapshot.rows(connection, """
                SELECT source_table,target_table,column_mapping->0->>'sourceColumn',cardinality
                FROM query_schema_relation WHERE source_table IN ('task','task_project','task_step')
                  AND is_deleted=0 ORDER BY source_table,target_table
                """));
    }

    private static void checkBoard(Statement statement) throws SQLException {
        statement.execute("""
                INSERT INTO task_project(id,user_id,name,icon,color)
                VALUES (1,7,'同名项目','book','#059ACa'),(2,7,'同名项目','book','#059ACa')
                """);
        statement.execute("INSERT INTO task(id,user_id,title) VALUES(1,7,'独立任务')");
        statement.execute("""
                INSERT INTO task(id,user_id,title,project_id,planned_date,due_date,start_time)
                VALUES (2,7,'项目任务',1,'2026-12-20','2026-12-19','2026-12-20 09:00:00')
                """);
        statement.execute("INSERT INTO task_step(id,user_id,task_id,title,is_completed) VALUES(1,7,1,'独立步骤',1)");
        for (String sql : List.of(
                "UPDATE task_project SET color='#123'",
                "UPDATE task_project SET name=' '",
                "UPDATE task_project SET version=-1",
                "UPDATE task SET title=' '",
                "UPDATE task SET status=3",
                "UPDATE task SET priority=-1",
                "UPDATE task SET is_starred=2",
                "UPDATE task SET version=-1",
                "UPDATE task SET status=2",
                "UPDATE task SET completed_at=CURRENT_TIMESTAMP",
                "UPDATE task SET start_time='2026-12-20 09:00:00' WHERE id=1",
                "UPDATE task SET end_time='2026-12-20 12:00:00' WHERE id=1",
                "UPDATE task SET planned_date=NULL WHERE id=2",
                "UPDATE task SET planned_date='2026-12-21' WHERE id=2",
                "UPDATE task SET end_time=start_time WHERE id=2",
                "UPDATE task SET end_time='2026-12-21 10:00:00' WHERE id=2",
                "UPDATE task_step SET title=''",
                "UPDATE task_step SET is_completed=2")) {
            assertEquals(
                    "23514",
                    assertThrows(SQLException.class, () -> statement.execute(sql), sql)
                            .getSQLState(),
                    sql);
        }
        assertEquals(1, statement.executeUpdate("UPDATE task SET end_time='2026-12-20 10:00:00' WHERE id=2"));
        assertEquals(1, statement.executeUpdate("UPDATE task SET status=2,completed_at=CURRENT_TIMESTAMP WHERE id=2"));
        assertEquals(1, statement.executeUpdate("UPDATE task SET status=0,completed_at=NULL WHERE id=2"));
    }
}
