package top.aiolife.sso.query;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import top.aiolife.AioLifeMain;
import top.aiolife.sso.mapper.UserMapper;
import top.aiolife.sso.mapper.UserSecondaryLockMenuMapper;
import top.aiolife.sso.pojo.entity.UserEntity;
import top.aiolife.sso.pojo.entity.UserSecondaryLockMenuEntity;
import top.aiolife.sso.service.IApiKeyService;
import top.aiolife.sso.service.UserLastActiveStore;
import top.aiolife.sso.util.PasswordUtil;
import top.aiolife.support.PostgresFixture;
import top.aiolife.system.mapper.ISysMenuMapper;
import top.aiolife.system.pojo.entity.SysMenuEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 必须通过独立的测试 PostgreSQL / Redis 环境运行，不能连接业务环境。 */
@ActiveProfiles("test")
@SpringBootTest(
        classes = AioLifeMain.class,
        properties = {
            "aio.life.neo4j.enabled=false",
            "aio.life.query-access.enabled=true",
            "aio.life.query-access.service-key=fixture-service-key-at-least-32-characters"
        })
@AutoConfigureMockMvc
@Transactional
class QueryAccessHttpIntegrationTest {
    private static final String KEY = "fixture-service-key-at-least-32-characters";
    private static final GenericContainer<?> REDIS =
            new GenericContainer<>("redis:7-alpine").withExposedPorts(6379).waitingFor(Wait.forListeningPort());

    @DynamicPropertySource
    static void 隔离数据库与Redis(DynamicPropertyRegistry properties) throws Exception {
        PostgresFixture.register(properties);
        REDIS.start();
        properties.add("spring.data.redis.host", REDIS::getHost);
        properties.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        properties.add("spring.data.redis.password", () -> "");
    }

    @AfterAll
    static void 关闭测试容器() {
        REDIS.stop();
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    UserMapper users;

    @Autowired
    QueryGrantStore store;

    @Autowired
    UserLastActiveStore lastActive;

    @Autowired
    IApiKeyService apiKeys;

    @Autowired
    ISysMenuMapper menus;

    @Autowired
    UserSecondaryLockMenuMapper locks;

    private final List<String> tokens = new ArrayList<>();
    private final List<String> grants = new ArrayList<>();
    private long userId;
    private String session;

    @BeforeEach
    void setup() {
        UserEntity user = new UserEntity();
        user.setUsername("query_" + UUID.randomUUID().toString().replace("-", ""));
        user.setNickname("查询测试账号");
        user.setRole("user");
        user.setIsDeleted(0);
        users.insert(user);
        userId = user.getId();
        session = StpUtil.getStpLogic().createLoginSession(userId);
        tokens.add(session);
    }

    @AfterEach
    void cleanup() {
        grants.forEach(store::delete);
        tokens.forEach(StpUtil::logoutByTokenValue);
    }

    private JsonNode issue() throws Exception {
        String body = mvc.perform(post("/query/access-token")
                        .header("Authorization", "Bearer " + session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"appId\":\"aio-life-query\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        var data = json.readTree(body).path("data");
        grants.add(data.path("grantId").asString());
        return data;
    }

    private JsonNode evaluate(JsonNode grant, String key) throws Exception {
        String body = mvc.perform(post(QueryAccessController.INTERNAL_EVALUATE_PATH)
                        .header("X-AIO-Query-Service-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(
                                Map.of("token", grant.path("accessToken").asString(), "dataset", "time_record"))))
                .andReturn()
                .getResponse()
                .getContentAsString();
        return json.readTree(body);
    }

    @Test
    void 显式授权返回字符串身份且密钥不能从公开凭据恢复() throws Exception {
        var grant = issue();
        assertEquals(300, grant.path("expiresIn").asInt());
        var result = evaluate(grant, KEY);
        assertEquals(0, result.path("code").intValue());
        assertTrue(result.path("data").path("userId").isString());
        assertEquals(Long.toString(userId), result.path("data").path("userId").asString());
        assertEquals("ai_time_reader", result.path("data").path("role").asString());
        assertNotEquals(
                grant.path("accessToken").asString(),
                store.read(grant.path("grantId").asString()).tokenHash());
        assertNotEquals(0, evaluate(grant, "forged").path("code").intValue());
    }

    @Test
    void 撤销及原会话失效立即拒绝() throws Exception {
        var revoked = issue();
        mvc.perform(delete("/query/grants/" + revoked.path("grantId").asString())
                        .header("Authorization", "Bearer " + session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        assertNotEquals(0, evaluate(revoked, KEY).path("code").intValue());
        var expiredSession = issue();
        StpUtil.logoutByTokenValue(session);
        assertNotEquals(0, evaluate(expiredSession, KEY).path("code").intValue());
    }

    @Test
    void 账号删除和过期授权不能访问() throws Exception {
        var expired = issue();
        var old = store.read(expired.path("grantId").asString());
        store.delete(expired.path("grantId").asString());
        store.create(
                expired.path("grantId").asString(),
                new QueryAccessModels.Grant(old.tokenHash(), old.userId(), old.appId(), old.authorizerToken(), 1));
        assertNotEquals(0, evaluate(expired, KEY).path("code").intValue());
        var deleted = issue();
        users.deleteById(userId);
        assertNotEquals(0, evaluate(deleted, KEY).path("code").intValue());
    }

    @Test
    void ApiKey不能签发授权且未知应用不能自动授权() throws Exception {
        var key = apiKeys.generateApiKey(userId, "query-fixture", 1);
        mvc.perform(post("/query/access-token")
                        .header("Authorization", "Bearer " + key.getApiKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"appId\":\"aio-life-query\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/query/access-token")
                        .header("Authorization", "Bearer " + session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"appId\":\"unknown\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post(QueryAccessController.INTERNAL_EVALUATE_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"invalid\",\"dataset\":\"time_record\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void 锁定时迹页面不影响当前账号查询() throws Exception {
        var grant = issue();
        assertEquals(0, evaluate(grant, KEY).path("code").intValue());
        // CI 已通过初始化脚本创建菜单；复用现有记录，空库才补充测试夹具。
        SysMenuEntity menu = menus.selectOne(
                new LambdaQueryWrapper<SysMenuEntity>().eq(SysMenuEntity::getPath, "/time/time-tracker"));
        if (menu == null) {
            menu = new SysMenuEntity();
            menu.setPath("/time/time-tracker");
            menu.setName("查询锁测试");
            menu.setVisibleClients(3);
            menu.fillCreateCommonField(userId);
            menus.insert(menu);
        }
        UserSecondaryLockMenuEntity lock = new UserSecondaryLockMenuEntity();
        lock.setUserId(userId);
        lock.setMenuId(menu.getId());
        lock.fillCreateCommonField(userId);
        locks.insert(lock);
        assertEquals(0, evaluate(grant, KEY).path("code").intValue());
        mvc.perform(post(QueryAccessController.INTERNAL_CHECK_TOKEN_PATH)
                        .header("Authorization", "Bearer " + session)
                        .header("X-AIO-Query-Service-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dataset\":\"time_record\"}"))
                .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    void 直接校验登录Token且退出立即失效() throws Exception {
        var result = checkToken(session, KEY);
        assertEquals(0, result.path("code").intValue());
        assertEquals(Long.toString(userId), result.at("/data/userId").stringValue());
        assertEquals("login", result.at("/data/credentialType").asString());
        assertTrue(result.at("/data/credentialId").asString().matches("[a-f0-9]{32}"));
        assertFalse(result.toString().contains(session));
        assertNotEquals(0, checkToken(session, "invalid").path("code").intValue());
        StpUtil.logoutByTokenValue(session);
        mvc.perform(post(QueryAccessController.INTERNAL_CHECK_TOKEN_PATH)
                        .header("Authorization", "Bearer " + session)
                        .header("X-AIO-Query-Service-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dataset\":\"time_record\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 页面锁和解锁会话不影响本人普通业务接口与Query() throws Exception {
        String menuPath = "/time/time-tracker";
        SysMenuEntity menu =
                menus.selectOne(new LambdaQueryWrapper<SysMenuEntity>().eq(SysMenuEntity::getPath, menuPath));
        if (menu == null) {
            menu = new SysMenuEntity();
            menu.setPath(menuPath);
            menu.setName("时迹锁测试");
            menu.setVisibleClients(3);
            menu.fillCreateCommonField(userId);
            menus.insert(menu);
        }
        var lock = new UserSecondaryLockMenuEntity();
        lock.setUserId(userId);
        lock.setMenuId(menu.getId());
        lock.fillCreateCommonField(userId);
        locks.insert(lock);
        var user = new UserEntity();
        user.setId(userId);
        user.setSecondaryPassword(PasswordUtil.hashPassword("0123"));
        users.updateById(user);

        String otherSession = StpUtil.getStpLogic().createLoginSession(userId);
        tokens.add(otherSession);
        String apiKey =
                apiKeys.generateApiKey(userId, "session-lock-fixture", 1).getApiKey();
        String verifyBody = json.writeValueAsString(Map.of("password", "0123", "menuPath", menuPath));
        assertEquals(0, checkToken(session, KEY).path("code").intValue());
        mvc.perform(post("/auth/secondary-verify")
                        .header("Authorization", "Bearer " + session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(verifyBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        assertEquals(0, checkToken(session, KEY).path("code").intValue());
        assertEquals(0, checkToken(otherSession, KEY).path("code").intValue());
        assertEquals(0, checkToken(apiKey, KEY).path("code").intValue());
        mvc.perform(get("/timeRecord/query").param("date", "2026-11-20").header("Authorization", "Bearer " + session))
                .andExpect(jsonPath("$.code").value(0));
        for (String credential : List.of(otherSession, apiKey)) {
            mvc.perform(get("/timeRecord/query")
                            .param("date", "2026-11-20")
                            .header("Authorization", "Bearer " + credential))
                    .andExpect(jsonPath("$.code").value(0));
        }
        mvc.perform(post("/auth/secondary-verify")
                        .header("Authorization", "Bearer " + apiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(verifyBody))
                .andExpect(status().isForbidden());

        var grant = issue();
        assertEquals(0, evaluate(grant, KEY).path("code").intValue());
        StpUtil.logoutByTokenValue(session);
        assertNotEquals(0, evaluate(grant, KEY).path("code").intValue());
        assertEquals(0, checkToken(otherSession, KEY).path("code").intValue());
    }

    @Test
    void 直接校验ApiKey且删除及过期立即失效() throws Exception {
        var key = apiKeys.generateApiKey(userId, "query-direct-fixture", null);
        assertEquals(
                "api_key",
                checkToken(key.getApiKey(), KEY).at("/data/credentialType").asString());
        apiKeys.removeById(key.getId());
        mvc.perform(post(QueryAccessController.INTERNAL_CHECK_TOKEN_PATH)
                        .header("Authorization", "Bearer " + key.getApiKey())
                        .header("X-AIO-Query-Service-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dataset\":\"time_record\"}"))
                .andExpect(status().isUnauthorized());
        var expired = apiKeys.generateApiKey(userId, "expired", 1);
        expired.setExpiredAt(java.time.LocalDateTime.now().minusSeconds(1));
        apiKeys.updateById(expired);
        mvc.perform(post(QueryAccessController.INTERNAL_CHECK_TOKEN_PATH)
                        .header("Authorization", "Bearer " + expired.getApiKey())
                        .header("X-AIO-Query-Service-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dataset\":\"time_record\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 服务密钥不能代替用户凭据且删除账号不能查询() throws Exception {
        mvc.perform(post(QueryAccessController.INTERNAL_CHECK_TOKEN_PATH)
                        .header("X-AIO-Query-Service-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dataset\":\"time_record\"}"))
                .andExpect(status().isUnauthorized());
        users.deleteById(userId);
        mvc.perform(post(QueryAccessController.INTERNAL_CHECK_TOKEN_PATH)
                        .header("Authorization", "Bearer " + session)
                        .header("X-AIO-Query-Service-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dataset\":\"time_record\"}"))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @CsvSource({
        "exercise_record,exercise,/record/exercise",
        "read_record,reading,/record/read",
        "movie,movie,/record/movie",
        "b_video,video,/record/videoWatch",
        "event_record,event,/record/event-records",
        "income_month,income,/finance/income"
    })
    void 各已发布数据集按账号授权且不继承页面锁(String dataset, String domain, String path) throws Exception {
        var decision = checkToken(session, KEY, dataset);
        assertEquals(0, decision.path("code").intValue());
        assertEquals("ai_" + domain + "_reader", decision.at("/data/role").asString());
        assertEquals(domain + ".read", decision.at("/data/scopes/0").asString());
        var apiKey = apiKeys.generateApiKey(userId, "query-dataset-fixture", 1);
        assertEquals(
                0, checkToken(apiKey.getApiKey(), KEY, dataset).path("code").intValue());
        SysMenuEntity menu = menus.selectOne(new LambdaQueryWrapper<SysMenuEntity>().eq(SysMenuEntity::getPath, path));
        if (menu == null) {
            menu = new SysMenuEntity();
            menu.setPath(path);
            menu.setName("查询业务锁测试");
            menu.setVisibleClients(3);
            menu.fillCreateCommonField(userId);
            menus.insert(menu);
        }
        var lock = new UserSecondaryLockMenuEntity();
        lock.setUserId(userId);
        lock.setMenuId(menu.getId());
        lock.fillCreateCommonField(userId);
        locks.insert(lock);
        assertEquals(0, checkToken(session, KEY, dataset).path("code").intValue());
        assertEquals(
                0, checkToken(apiKey.getApiKey(), KEY, dataset).path("code").intValue());
        var catalog = checkToken(session, KEY, "catalog");
        assertEquals(0, catalog.path("code").intValue());
        assertEquals("ai_query_catalog", catalog.at("/data/role").asString());
        assertEquals(0, checkToken(session, KEY, "time_record").path("code").intValue());
    }

    @Test
    void 未发布数据集不能获得查询角色() throws Exception {
        assertNotEquals(0, checkToken(session, KEY, "user").path("code").intValue());
        assertEquals(
                "ai_query_catalog",
                checkToken(session, KEY, "catalog").at("/data/role").asString());
    }

    @Test
    void 确认旧活跃时间不会丢弃Redis中的较新记录() {
        String id = Long.toString(userId);
        lastActive.record(id, 1_000, 0);
        assertTrue(lastActive.pending(500).contains(id));
        lastActive.record(id, 2_000, 0);
        lastActive.acknowledge(id, "1000");
        assertTrue(lastActive.pending(500).contains(id));
        assertEquals(List.of("2000"), lastActive.timestamps(List.of(id)));
        lastActive.acknowledge(id, "2000");
        assertFalse(lastActive.pending(500).contains(id));
    }

    private JsonNode checkToken(String token, String key) throws Exception {
        return checkToken(token, key, "time_record");
    }

    private JsonNode checkToken(String token, String key, String dataset) throws Exception {
        var response = mvc.perform(post(QueryAccessController.INTERNAL_CHECK_TOKEN_PATH)
                        .header("Authorization", "Bearer " + token)
                        .header("X-AIO-Query-Service-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("dataset", dataset))))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn()
                .getResponse();
        return json.readTree(response.getContentAsString());
    }
}
