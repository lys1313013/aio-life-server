package top.aiolife.sso.extension;

import cn.dev33.satoken.stp.StpUtil;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import top.aiolife.AioLifeMain;
import top.aiolife.core.id.AttachmentKey;
import top.aiolife.record.enums.AttachmentBizType;
import top.aiolife.record.pojo.vo.AttachmentVO;
import top.aiolife.record.service.IAttachmentService;
import top.aiolife.sso.mapper.UserMapper;
import top.aiolife.sso.pojo.entity.UserEntity;
import top.aiolife.sso.service.AuthAttemptStore;
import top.aiolife.sso.service.AuthAttemptStore.EmailPurpose;
import top.aiolife.sso.util.PasswordUtil;
import top.aiolife.support.PostgresFixture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
    private static final GenericContainer<?> REDIS =
            new GenericContainer<>("redis:7-alpine").withExposedPorts(6379).waitingFor(Wait.forListeningPort());

    @DynamicPropertySource
    static void isolatedServices(DynamicPropertyRegistry properties) throws Exception {
        PostgresFixture.register(properties);
        REDIS.start();
        properties.add("spring.data.redis.host", REDIS::getHost);
        properties.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        properties.add("spring.data.redis.password", () -> "");
    }

    @AfterAll
    static void stopServices() {
        REDIS.stop();
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    UserMapper users;

    @Autowired
    AuthAttemptStore authAttempts;

    @MockitoBean
    IAttachmentService attachments;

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
        assertTrue(credentials.path("userId").isString());
        assertEquals(userId, credentials.path("userId").asString());
        assertEquals("浏览器授权测试", credentials.path("displayName").asString());
        request("exchange", Map.of("code", code, "codeVerifier", VERIFIER), null)
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 插件可按BV号查找并移除本人的视频记录() throws Exception {
        String token = bearer(exchange(authorize()));
        String bvid = "BV1AbCdEfGh2";
        responseData(mvc.perform(post("/b-video/tagVideo")
                .header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of(
                        "bvid",
                        bvid,
                        "title",
                        "分集视频",
                        "url",
                        "https://www.bilibili.com/video/" + bvid,
                        "durationSeconds",
                        200,
                        "watchedDurationSeconds",
                        100,
                        "episodes",
                        2,
                        "currentEpisode",
                        2,
                        "status",
                        "in_progress")))));
        var record = responseData(
                mvc.perform(get("/b-video/by-bvid").param("bvid", bvid).header("Authorization", token)));
        assertTrue(record.path("id").isString());
        String id = record.path("id").asString();
        mvc.perform(get("/b-video/{id}", id).header("Authorization", token)).andExpect(status().isForbidden());
        assertTrue(responseData(mvc.perform(delete("/b-video/{id}", id).header("Authorization", token)))
                .asBoolean());
        assertTrue(responseData(
                        mvc.perform(get("/b-video/by-bvid").param("bvid", bvid).header("Authorization", token)))
                .isNull());
    }

    @Test
    void 插件可读取当前账号衣物分类树但不能维护分类() throws Exception {
        String token = bearer(exchange(authorize()));
        String name = "测试上衣";
        responseData(mvc.perform(post("/wardrobe/categories")
                .header("Authorization", webToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("name", name)))));
        var roots = responseData(mvc.perform(get("/wardrobe/categories").header("Authorization", token)));
        var root = roots.valueStream()
                .filter(row -> name.equals(row.path("name").asString()))
                .findFirst()
                .orElseThrow();
        assertTrue(root.path("id").isString());
        var body = json.writeValueAsBytes(Map.of("parentId", root.path("id").asString(), "name", "短袖"));
        responseData(mvc.perform(post("/wardrobe/categories")
                .header("Authorization", webToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)));
        var tree = responseData(mvc.perform(get("/wardrobe/categories").header("Authorization", token)));
        var child = tree.valueStream()
                .filter(row -> name.equals(row.path("name").asString()))
                .findFirst()
                .orElseThrow()
                .path("children")
                .get(0);
        assertTrue(child.path("id").isString());
        assertEquals(root.path("id"), child.path("parentId"));
        assertEquals("短袖", child.path("name").asString());
        mvc.perform(post("/wardrobe/categories")
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden());
        var options = responseData(mvc.perform(get("/capture/options").header("Authorization", token)));
        assertFalse(options.has("wardrobeCategories"));

        var draft = json.createObjectNode()
                .put("amountConfirmed", true)
                .put("idempotencyKey", UUID.randomUUID().toString());
        var order = draft.putObject("order")
                .put("platform", "taobao")
                .put("orderNo", "123456789")
                .put("sourceUrl", "https://trade.tmall.com/detail/orderDetail.htm")
                .put("orderStatus", "completed")
                .put("paidAmount", "10.00");
        order.putArray("items")
                .addObject()
                .put("title", "模拟短袖")
                .put("quantity", 1)
                .put("sourceItemId", "line1")
                .put("sku", "100001")
                .put("paidAmount", "10.00");
        draft.putArray("assets")
                .addObject()
                .put("kind", "wardrobe")
                .put("unitIndex", 1)
                .put("sourceItemId", "line1")
                .putObject("fields")
                .put("categoryId", child.path("id").asString());
        var saved = responseData(mvc.perform(post("/capture/purchase/commit")
                .header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(draft))));
        String itemId = saved.path("assets").get(0).path("id").asString();
        String path = "/wardrobe/items/{id}";
        var item = responseData(mvc.perform(get(path, itemId).header("Authorization", token)));
        assertEquals(child.path("id"), item.path("categoryId"));
        responseData(mvc.perform(put(path, itemId)
                .header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"categoryId\":null}")));
        var cleared = responseData(mvc.perform(get(path, itemId).header("Authorization", token)));
        assertTrue(cleared.path("categoryId").isNull());
        assertEquals("模拟短袖", cleared.path("name").asString());
    }

    @Test
    void 插件按件录入生活用品并保留分类使用周期和跨入口查重信息() throws Exception {
        String token = bearer(exchange(authorize()));
        var options = responseData(mvc.perform(get("/capture/options").header("Authorization", token)));
        assertTrue(options.path("householdCapture").booleanValue());
        var root = options.path("householdTypes")
                .valueStream()
                .filter(row -> "口腔护理".equals(row.path("name").asString()))
                .findFirst()
                .orElseThrow();
        var type = root.path("children")
                .valueStream()
                .filter(row -> "牙刷".equals(row.path("name").asString()))
                .findFirst()
                .orElseThrow();
        assertTrue(root.path("id").isString());
        assertTrue(type.path("id").isString());

        var draft = json.createObjectNode()
                .put("amountConfirmed", true)
                .put("idempotencyKey", UUID.randomUUID().toString());
        var order = draft.putObject("order")
                .put("platform", "jd")
                .put("orderNo", "9007199254740993123")
                .put("sourceUrl", "https://details.jd.com/normal/item.action")
                .put("orderStatus", "paid")
                .put("paidAmount", "10.01")
                .put("shopName", "测试店铺")
                .put("paidAt", "2026-11-01 12:00:00");
        order.putArray("items")
                .addObject()
                .put("title", "软毛牙刷")
                .put("quantity", 2)
                .put("sourceItemId", "line1")
                .put("sku", "987654321")
                .put("spec", "单支");
        var assets = draft.putArray("assets");
        var first = assets.addObject()
                .put("kind", "household")
                .put("sourceItemId", "line1")
                .put("unitIndex", 1);
        first.putObject("fields")
                .put("typeId", type.path("id").asString())
                .put("location", "浴室")
                .put("status", 1)
                .put("startDate", "2026-11-02")
                .put("expiryDate", "2027-10-01")
                .put("afterOpenMonths", 6)
                .put("replacementDays", 30);
        var saved = responseData(mvc.perform(post("/capture/purchase/commit")
                .header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(draft))));
        assertEquals(1, saved.path("createdCount").intValue());
        var asset = saved.path("assets").get(0);
        assertEquals("household", asset.path("kind").asString());
        assertTrue(asset.path("id").isString());
        String path = "/household/items/" + asset.path("id").asString();
        var item = responseData(mvc.perform(get(path).header("Authorization", token)));
        assertEquals(type.path("id"), item.path("typeId"));
        assertEquals("口腔护理 / 牙刷", item.path("typeName").asString());
        assertEquals("软毛牙刷", item.path("name").asString());
        assertEquals("单支", item.path("spec").asString());
        assertEquals("2026-11-01", item.path("purchaseDate").asString());
        assertEquals("测试店铺", item.path("purchasePlace").asString());
        assertEquals(
                501, item.path("purchasePrice").decimalValue().movePointRight(2).intValueExact());
        assertEquals("浴室", item.path("location").asString());
        assertEquals("2027-05-02", item.path("effectiveExpiryDate").asString());
        assertEquals("2026-12-02", item.path("replacementDate").asString());

        var edited = responseData(mvc.perform(put(path)
                .header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("name", "备用牙刷", "status", 0)))));
        assertTrue(edited.path("typeId").isNull());
        assertEquals(0, edited.path("status").intValue());
        var preview = responseData(mvc.perform(post("/capture/purchase/preview")
                .header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(order))));
        assertEquals("10.01", preview.at("/draft/items/0/paidAmount").asString());
        assertTrue(preview.path("warnings").isEmpty());
        assertEquals(saved.path("assets"), preview.path("existingAssets"));

        // 同一订单从其他入口继续录入，只补齐剩余件。
        first.put("kind", "wardrobe").remove("fields");
        assets.addObject().put("kind", "device").put("sourceItemId", "line1").put("unitIndex", 2);
        draft.put("idempotencyKey", UUID.randomUUID().toString());
        var mixed = responseData(mvc.perform(post("/capture/purchase/commit")
                .header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(draft))));
        assertEquals("mixed", mixed.path("operation").asString());
        assertEquals(1, mixed.path("createdCount").intValue());
        assertEquals(asset, mixed.path("assets").get(0));
        assertEquals("device", mixed.path("assets").get(1).path("kind").asString());
        var device = responseData(mvc.perform(
                get("/device/{id}", mixed.path("assets").get(1).path("id").asString())
                        .header("Authorization", token)));
        assertEquals(
                500,
                device.path("purchasePrice").decimalValue().movePointRight(2).intValueExact());
        assertEquals(
                "备用牙刷",
                responseData(mvc.perform(get(path).header("Authorization", token)))
                        .path("name")
                        .asString());
        mvc.perform(get("/household/items").header("Authorization", token)).andExpect(status().isForbidden());
        mvc.perform(delete(path).header("Authorization", token)).andExpect(status().isForbidden());
    }

    @Test
    void 无订单生活用品保留未知价格且另一次录入可新增() throws Exception {
        String token = bearer(exchange(authorize()));
        var draft = json.createObjectNode().put("amountConfirmed", true);
        var order = draft.putObject("order")
                .put("platform", "taobao")
                .put("orderStatus", "unknown")
                .put("sourceUrl", "https://detail.tmall.com/item.htm?id=90071992547409939");
        order.putArray("items")
                .addObject()
                .put("title", "毛巾")
                .put("quantity", 1)
                .put("sourceItemId", "item")
                .put("sku", "90071992547409939");
        draft.putArray("assets")
                .addObject()
                .put("kind", "household")
                .put("sourceItemId", "item")
                .put("unitIndex", 1);
        for (int i = 0; i < 2; i++) {
            draft.put("idempotencyKey", UUID.randomUUID().toString());
            var saved = responseData(mvc.perform(post("/capture/purchase/commit")
                    .header("Authorization", token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsBytes(draft))));
            assertEquals(1, saved.path("createdCount").intValue());
            String id = saved.path("assets").get(0).path("id").asString();
            var item = responseData(mvc.perform(get("/household/items/{id}", id).header("Authorization", token)));
            assertTrue(item.path("purchasePrice").isNull());
            assertTrue(item.path("purchaseDate").isNull());
            assertEquals(0, item.path("status").intValue());
        }
    }

    @Test
    void 插件不能按编号读取或修改其他账号的生活用品() throws Exception {
        String owner = webToken;
        var items = responseData(mvc.perform(post("/household/items")
                .header("Authorization", owner)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("name", "毛巾", "status", 0, "quantity", 1)))));
        String path = "/household/items/" + items.get(0).path("id").asString();

        login();
        String other = bearer(exchange(authorize()));
        mvc.perform(get(path).header("Authorization", other))
                .andExpect(jsonPath("$.message").value("生活用品不存在或无权操作"))
                .andExpect(jsonPath("$.data").doesNotExist());
        mvc.perform(put(path)
                        .header("Authorization", other)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("name", "错误修改", "status", 1))))
                .andExpect(jsonPath("$.message").value("生活用品不存在或无权操作"));
        assertEquals(
                "毛巾",
                responseData(mvc.perform(get(path).header("Authorization", owner)))
                        .path("name")
                        .asString());
    }

    @Test
    void 插件上传限于五种采集封面并返回附件UUID() throws Exception {
        String token = bearer(exchange(authorize()));
        var file = new MockMultipartFile("file", "capture.png", "image/png", new byte[] {1});
        for (var type : List.of(
                AttachmentBizType.READ_RECORD,
                AttachmentBizType.MOVIE,
                AttachmentBizType.DEVICE,
                AttachmentBizType.WARDROBE_ITEM,
                AttachmentBizType.HOUSEHOLD_ITEM)) {
            var uploaded = new AttachmentVO();
            uploaded.setId(AttachmentKey.next());
            when(attachments.upload(file, type)).thenReturn(uploaded);
            var data = responseData(mvc.perform(multipart("/file/upload")
                    .file(file)
                    .param("bizType", type.getBizType())
                    .header("Authorization", token)));
            assertEquals(uploaded.getId(), data.path("id").asString());
        }
        mvc.perform(multipart("/file/upload")
                        .file(file)
                        .param("bizType", AttachmentBizType.AVATAR.getBizType())
                        .header("Authorization", token))
                .andExpect(status().isForbidden());
    }

    @Test
    void 插件凭据可同步豆瓣且不能访问无关接口并可续期撤销() throws Exception {
        var credentials = exchange(authorize());
        String access = bearer(credentials);
        mvc.perform(get("/auth/info").header("Authorization", access)).andExpect(status().isForbidden());
        mvc.perform(get("/capture/options").header("Authorization", access))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        assertEquals("created", sync(access, "not_started").path("operation").asString());
        assertEquals("updated", sync(access, "completed").path("operation").asString());
        assertEquals("deleted", sync(access, "removed").path("operation").asString());

        var refreshed = responseData(request(
                "refresh",
                Map.of("refreshToken", credentials.path("refreshToken").asString()),
                null));
        assertEquals(userId, refreshed.path("userId").asString());
        mvc.perform(get("/capture/options").header("Authorization", access)).andExpect(status().isUnauthorized());
        mvc.perform(get("/capture/options").header("Authorization", bearer(refreshed)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
        request(
                        "refresh",
                        Map.of("refreshToken", credentials.path("refreshToken").asString()),
                        null)
                .andExpect(status().isUnauthorized());
        request("revoke", Map.of("refreshToken", refreshed.path("refreshToken").asString()), null)
                .andExpect(status().isOk());
        mvc.perform(get("/capture/options").header("Authorization", bearer(refreshed)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 找回密码使旧授权码和插件会话失效() throws Exception {
        var credentials = exchange(authorize());
        String pendingCode = authorize();
        String resetCode = authAttempts.issueEmailCode(EmailPurpose.RESET_PASSWORD, email, "127.0.0.1");
        responseData(mvc.perform(post("/auth/resetPassword")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(
                        Map.of("email", email, "code", resetCode, "password", "Replaced-password-2026")))));

        mvc.perform(get("/capture/options").header("Authorization", bearer(credentials)))
                .andExpect(status().isUnauthorized());
        request(
                        "refresh",
                        Map.of("refreshToken", credentials.path("refreshToken").asString()),
                        null)
                .andExpect(status().isUnauthorized());
        request("exchange", Map.of("code", pendingCode, "codeVerifier", VERIFIER), null)
                .andExpect(status().isUnauthorized());

        webToken = "Bearer " + StpUtil.getStpLogic().createLoginSession(Long.valueOf(userId));
        var renewed = exchange(authorize());
        mvc.perform(get("/capture/options").header("Authorization", bearer(renewed)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    private String authorize() throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(VERIFIER.getBytes(StandardCharsets.US_ASCII));
        String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        request("authorize", Map.of("codeChallenge", challenge), null).andExpect(status().isUnauthorized());
        return responseData(request("authorize", Map.of("codeChallenge", challenge), webToken)
                        .andExpect(header().string("Cache-Control", "no-store")))
                .asString();
    }

    private JsonNode exchange(String code) throws Exception {
        return responseData(request("exchange", Map.of("code", code, "codeVerifier", VERIFIER), null));
    }

    private JsonNode sync(String token, String state) throws Exception {
        return responseData(mvc.perform(post("/capture/douban/sync")
                .header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of(
                        "url",
                        "https://movie.douban.com/subject/36445098/",
                        "idempotencyKey",
                        UUID.randomUUID().toString(),
                        "status",
                        state,
                        "metadata",
                        Map.of("title", "隔离测试影视", "type", 1, "totalProgress", 1))))));
    }

    private ResultActions request(String action, Map<String, String> jsonBody, String bearer) throws Exception {
        var request =
                post(ROOT + action).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(jsonBody));
        if (bearer != null) {
            request.header("Authorization", bearer);
        }
        return mvc.perform(request);
    }

    private JsonNode responseData(ResultActions request) throws Exception {
        var result = request.andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn()
                .getResponse();
        return json.readTree(result.getContentAsByteArray()).path("data");
    }

    private static String bearer(JsonNode session) {
        return "Bearer " + session.path("accessToken").asString();
    }
}
