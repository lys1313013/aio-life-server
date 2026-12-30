package top.aiolife.record.api;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.stp.StpInterface;
import cn.dev33.satoken.stp.StpUtil;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import top.aiolife.sso.util.PasswordUtil;
import top.aiolife.support.PostgresFixture;

import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 走真实的登录拦截、菜单树、Redis 会话授权及 JSON 序列化。 */
@RecordApplicationTest
@DirtiesContext
@Transactional
class AnnualReportHttpIntegrationTest {
    private static final String REPORT = "/profile/annual-report";
    private static SaTokenDao previousDao;
    private static StpInterface previousRoles;

    /** 由测试上下文管理容器，先关闭客户端，再释放 Redis 端口。 */
    @TestConfiguration(proxyBeanMethods = false)
    static class IsolatedRedis {
        @Bean(initMethod = "start", destroyMethod = "stop")
        GenericContainer<?> reportRedis() {
            return new GenericContainer<>("redis:7-alpine")
                    .withExposedPorts(6379)
                    .waitingFor(Wait.forListeningPort());
        }

        @Bean
        DynamicPropertyRegistrar redisProperties(GenericContainer<?> reportRedis) {
            return properties -> {
                properties.add("spring.data.redis.host", reportRedis::getHost);
                properties.add("spring.data.redis.port", () -> reportRedis.getMappedPort(6379));
                properties.add("spring.data.redis.password", () -> "");
            };
        }
    }

    @DynamicPropertySource
    static void isolatedServices(DynamicPropertyRegistry properties) throws Exception {
        // 在隔离上下文注册自己的 Redis 和角色查询组件之前，保存 Sa-Token 的全局引用。
        previousDao = SaManager.getSaTokenDao();
        previousRoles = SaManager.getStpInterface();
        var jdbc = PostgresFixture.register(properties);
        jdbc.execute(Files.readString(Path.of("sql/migrations/V20261110_02_006__menus.sql")));
        properties.add("aio.life.server.minio.endpoint", () -> "http://127.0.0.1:1");
        properties.add("aio.life.server.minio.bucket-name", () -> "annual-report-test");
        properties.add("aio.life.server.minio.access-key", () -> "annual-report-test");
        String secret = UUID.randomUUID().toString();
        properties.add("aio.life.server.minio.secret-key", () -> secret);
    }

    @AfterAll
    static void restoreSaTokenComponents() {
        // 其他用例可能复用已有的 Spring 上下文，不会重新注册这些组件。
        SaManager.setSaTokenDao(previousDao);
        SaManager.setStpInterface(previousRoles);
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate db;

    @Test
    void 移动入口可见且解锁只对本次登录生效() throws Exception {
        mvc.perform(get(REPORT)).andExpect(status().isUnauthorized());
        db.update(
                "INSERT INTO sys_user(id,username,nickname,role,secondary_password) VALUES(1,'annual','年报','user',?)",
                PasswordUtil.hashPassword("0123"));
        db.execute("""
                INSERT INTO memo(id,user_id,create_time,content) VALUES
                  (1,1,'2024-02-29','不能进入报告'),(2,2,'2024-03-01','其他账号');
                INSERT INTO user_secondary_lock_menu(id,user_id,menu_id) VALUES(1,1,1504);
                """);
        String owner = StpUtil.getStpLogic().createLoginSession(1L);
        String other = StpUtil.getStpLogic().createLoginSession(1L);
        try {
            String auth = "Bearer " + owner;
            mvc.perform(get("/menu/visuals").param("client", "mobile").header("Authorization", auth))
                    .andExpect(jsonPath("$.data.menus[*].path", hasItem("/profile")));
            mvc.perform(get(REPORT).param("year", "2024").header("Authorization", auth))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(jsonPath("$.code").value(0))
                    .andExpect(jsonPath("$.data.activeDays").value(0))
                    .andExpect(jsonPath("$.data.lockedMenuPath").value("/record/memo"))
                    .andExpect(jsonPath("$.data.first").value(nullValue()));
            mvc.perform(post("/auth/secondary-verify")
                            .header("Authorization", auth)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                            {"password":"0123","menuPath":"/record/memo"}
                            """))
                    .andExpect(jsonPath("$.code").value(0));
            mvc.perform(get(REPORT).param("year", "2024").header("Authorization", auth))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(0))
                    .andExpect(jsonPath("$.data.activeDays").value(1))
                    .andExpect(jsonPath("$.data.memos").value(1))
                    .andExpect(jsonPath("$.data.first.date").value("2024-02-29"))
                    .andExpect(jsonPath("$.data.first.sources[0]").value("memo"))
                    .andExpect(jsonPath("$.data.monthlyDays[1]").value(1))
                    .andExpect(jsonPath("$.data.expiresInMillis", greaterThan(0)))
                    .andExpect(jsonPath("$.data.lockedMenuPath").value(nullValue()));
            mvc.perform(get(REPORT).param("year", "2024").header("Authorization", "Bearer " + other))
                    .andExpect(jsonPath("$.data.memos").value(0))
                    .andExpect(jsonPath("$.data.lockedMenuPath").value("/record/memo"));
            db.update("INSERT INTO user_secondary_lock_menu(id,user_id,menu_id) VALUES(2,1,2200)");
            mvc.perform(get(REPORT).header("Authorization", auth))
                    .andExpect(jsonPath("$.code").value(2001))
                    .andExpect(jsonPath("$.data.menuPath").value("/profile"))
                    .andExpect(jsonPath("$.data.memos").doesNotExist());
        } finally {
            StpUtil.logoutByTokenValue(owner);
            StpUtil.logoutByTokenValue(other);
        }
    }
}
