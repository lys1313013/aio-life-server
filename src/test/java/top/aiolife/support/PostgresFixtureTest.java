package top.aiolife.support;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

@Tag("integration")
class PostgresFixtureTest {
    @Test
    void create_复用容器和模板时各测试库的表和写入互不影响() throws Exception {
        var first = new JdbcTemplate(PostgresFixture.create());
        first.execute("CREATE TABLE fixture_marker (id integer)");
        first.update("INSERT INTO fixture_marker VALUES (1)");
        var second = new JdbcTemplate(PostgresFixture.create());

        assertEquals(
                first.queryForObject("SELECT system_identifier FROM pg_control_system()", String.class),
                second.queryForObject("SELECT system_identifier FROM pg_control_system()", String.class));
        assertNotEquals(
                first.queryForObject("SELECT current_database()", String.class),
                second.queryForObject("SELECT current_database()", String.class));
        assertNull(second.queryForObject("SELECT to_regclass('public.fixture_marker')::text", String.class));
        assertEquals(1, first.queryForObject("SELECT count(*) FROM fixture_marker", Integer.class));
        assertEquals("task", second.queryForObject("SELECT to_regclass('public.task')::text", String.class));
    }
}
