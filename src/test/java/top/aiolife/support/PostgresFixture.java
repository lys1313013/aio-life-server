package top.aiolife.support;

import java.io.IOException;
import java.time.Duration;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

/**
 * 每个测试 JVM 按需启动一个 PostgreSQL 18 容器，由 Testcontainers 在 JVM 退出时回收。
 * 只对空模板执行一次迁移。各测试类使用独立的数据库，不共享表、序列或连接池。
 */
public final class PostgresFixture {
    private static final String USER = "postgres";
    private static final String PASSWORD = UUID.randomUUID().toString();
    private static final GenericContainer<?> POSTGRES = new GenericContainer<>("postgres:18-alpine")
            .withEnv("POSTGRES_PASSWORD", PASSWORD)
            .withEnv("POSTGRES_DB", "fixture_template")
            .withExposedPorts(5432)
            .waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*\\n", 2))
            .withStartupTimeout(Duration.ofMinutes(2));

    private static JdbcTemplate admin;
    private static int nextDatabase;

    private PostgresFixture() {}

    /** 模板使用无连接池的数据源，迁移结束后不能有连接占用模板库。 */
    public static synchronized DriverManagerDataSource create() throws IOException {
        if (admin == null) {
            POSTGRES.start();
            CurrentSchema.initializePostgresFixture(new JdbcTemplate(source("fixture_template")));
            admin = new JdbcTemplate(source("postgres"));
        }
        String name = "fixture_" + ++nextDatabase;
        admin.execute("CREATE DATABASE " + name + " TEMPLATE fixture_template");
        return source(name);
    }

    /** 始终覆盖 Spring 的数据源配置，不读取外部业务库。 */
    public static JdbcTemplate register(DynamicPropertyRegistry properties) throws IOException {
        var source = create();
        properties.add("spring.datasource.url", source::getUrl);
        properties.add("spring.datasource.username", source::getUsername);
        properties.add("spring.datasource.password", source::getPassword);
        return new JdbcTemplate(source);
    }

    private static DriverManagerDataSource source(String database) {
        String url = "jdbc:postgresql://" + POSTGRES.getHost() + ":" + POSTGRES.getMappedPort(5432)
                + "/" + database + "?stringtype=unspecified";
        return new DriverManagerDataSource(url, USER, PASSWORD);
    }
}
