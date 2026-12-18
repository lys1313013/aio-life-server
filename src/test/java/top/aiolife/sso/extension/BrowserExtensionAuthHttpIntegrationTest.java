package top.aiolife.sso.extension;

import cn.dev33.satoken.stp.StpUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import top.aiolife.AioLifeMain;
import top.aiolife.sso.mapper.UserMapper;
import top.aiolife.sso.pojo.entity.UserEntity;
import top.aiolife.sso.service.AuthAttemptStore;
import top.aiolife.sso.service.AuthAttemptStore.EmailPurpose;
import top.aiolife.sso.util.PasswordUtil;
import top.aiolife.support.CurrentSchema;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ActiveProfiles("test")
@SpringBootTest(classes = AioLifeMain.class, properties = "aio.life.neo4j.enabled=false")
@AutoConfigureMockMvc
@Transactional
class BrowserExtensionAuthHttpIntegrationTest {
    private static final String ROOT = "/auth/browser-extension/";
    private static final String VERIFIER = "a".repeat(43);
    private static final GenericContainer<?> POSTGRES = new GenericContainer<>("postgres:18-alpine")
            .withEnv("POSTGRES_PASSWORD", "fixture")
            .withEnv("POSTGRES_DB", "fixture")
            .withExposedPorts(5432)
            .waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*\\n", 2));
    private static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379).waitingFor(Wait.forListeningPort());

    @DynamicPropertySource
    static void isolatedServices(DynamicPropertyRegistry properties) throws Exception {
        POSTGRES.start();
        REDIS.start();
        String url = "jdbc:postgresql://" + POSTGRES.getHost() + ":" + POSTGRES.getMappedPort(5432)
                + "/fixture?stringtype=unspecified";
        CurrentSchema.initializePostgresFixture(new JdbcTemplate(new DriverManagerDataSource(url, "postgres", "fixture")));
        properties.add("spring.datasource.url", () -> url);
        properties.add("spring.datasource.username", () -> "postgres");
        properties.add("spring.datasource.password", () -> "fixture");
        properties.add("spring.data.redis.host", REDIS::getHost);
        properties.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        properties.add("spring.data.redis.password", () -> "");
    }

    @AfterAll
    static void stopServices() {
        REDIS.stop();
        POSTGRES.stop();
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserMapper users;
    @Autowired AuthAttemptStore authAttempts;
    private String webToken;
    private String userId;
    private String email;

    @BeforeEach
    void login() {
        UserEntity user = new UserEntity();
        user.setUsername("extension_" + UUID.randomUUID().toString().replace("-", ""));
        email = user.getUsername() + "@example.test";
        user.setEmail(email);
        user.setPassword(PasswordUtil.hashPassword(UUID.randomUUID().toString()));
        user.setNickname("浏览器授权测试");
        user.setRole("user");
        user.setIsDeleted(0);
        users.insert(user);
        userId = user.getId().toString();
        webToken = "Bearer " + StpUtil.getStpLogic().createLoginSession(user.getId());
    }

    @Test
    void 一次性授权码只允许正确的PKCE凭据兑换() throws Exception {
        String code = authorize();
        request("exchange", Map.of("code", code, "codeVerifier", "b".repeat(43)), null)
                .andExpect(status().isUnauthorized());
        JsonNode credentials = exchange(code);
        assertTrue(credentials.path("userId").isTextual());
        assertEquals(userId, credentials.path("userId").asText());
        assertEquals("浏览器授权测试", credentials.path("displayName").asText());
        request("exchange", Map.of("code", code, "codeVerifier", VERIFIER), null)
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 插件凭据可同步豆瓣且不能访问无关接口并可续期撤销() throws Exception {
        var credentials = exchange(authorize());
        String access = bearer(credentials);
        mvc.perform(get("/auth/info").header("Authorization", access)).andExpect(status().isForbidden());
        mvc.perform(get("/capture/options").header("Authorization", access))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0));
        assertEquals("created", sync(access, "not_started").path("operation").asText());
        assertEquals("updated", sync(access, "completed").path("operation").asText());
        assertEquals("deleted", sync(access, "removed").path("operation").asText());

        var refreshed = responseData(request("refresh", Map.of("refreshToken",
                credentials.path("refreshToken").asText()), null));
        assertEquals(userId, refreshed.path("userId").asText());
        mvc.perform(get("/capture/options").header("Authorization", access)).andExpect(status().isUnauthorized());
        mvc.perform(get("/capture/options").header("Authorization", bearer(refreshed)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0));
        request("refresh", Map.of("refreshToken", credentials.path("refreshToken").asText()), null)
                .andExpect(status().isUnauthorized());
        request("revoke", Map.of("refreshToken", refreshed.path("refreshToken").asText()), null)
                .andExpect(status().isOk());
        mvc.perform(get("/capture/options").header("Authorization", bearer(refreshed)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 找回密码使旧授权码和插件会话失效() throws Exception {
        var credentials = exchange(authorize());
        String pendingCode = authorize();
        String resetCode = authAttempts.issueEmailCode(EmailPurpose.RESET_PASSWORD, email, "127.0.0.1");
        responseData(mvc.perform(post("/auth/resetPassword").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("email", email, "code", resetCode,
                        "password", "Replaced-password-2026")))));

        mvc.perform(get("/capture/options").header("Authorization", bearer(credentials)))
                .andExpect(status().isUnauthorized());
        request("refresh", Map.of("refreshToken", credentials.path("refreshToken").asText()), null)
                .andExpect(status().isUnauthorized());
        request("exchange", Map.of("code", pendingCode, "codeVerifier", VERIFIER), null)
                .andExpect(status().isUnauthorized());

        webToken = "Bearer " + StpUtil.getStpLogic().createLoginSession(Long.valueOf(userId));
        var renewed = exchange(authorize());
        mvc.perform(get("/capture/options").header("Authorization", bearer(renewed)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0));
    }

    private String authorize() throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(VERIFIER.getBytes(StandardCharsets.US_ASCII));
        String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        request("authorize", Map.of("codeChallenge", challenge), null).andExpect(status().isUnauthorized());
        return responseData(request("authorize", Map.of("codeChallenge", challenge), webToken)
                .andExpect(header().string("Cache-Control", "no-store"))).asText();
    }

    private JsonNode exchange(String code) throws Exception {
        return responseData(request("exchange", Map.of("code", code, "codeVerifier", VERIFIER), null));
    }

    private JsonNode sync(String token, String state) throws Exception {
        return responseData(mvc.perform(post("/capture/douban/sync").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(Map.of(
                        "url", "https://movie.douban.com/subject/36445098/",
                        "idempotencyKey", UUID.randomUUID().toString(), "status", state,
                        "metadata", Map.of("title", "隔离测试影视", "type", 1, "totalProgress", 1))))));
    }

    private ResultActions request(String action, Map<String, String> jsonBody, String bearer) throws Exception {
        var request = post(ROOT + action).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(jsonBody));
        if (bearer != null) request.header("Authorization", bearer);
        return mvc.perform(request);
    }

    private JsonNode responseData(ResultActions request) throws Exception {
        var result = request.andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0))
                .andReturn().getResponse();
        return json.readTree(result.getContentAsByteArray()).path("data");
    }

    private static String bearer(JsonNode session) {
        return "Bearer " + session.path("accessToken").asText();
    }
}
