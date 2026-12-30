package top.aiolife.docs.mcp;

import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.dao.SaTokenDaoDefaultImpl;
import cn.dev33.satoken.dao.SaTokenDaoForRedisTemplate;
import cn.dev33.satoken.stp.StpInterface;
import cn.dev33.satoken.stp.StpUtil;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.config.CurrentUserConfig;
import top.aiolife.config.JsonConfig;
import top.aiolife.config.OpenApiConfig;
import top.aiolife.config.QueryParamsConfig;
import top.aiolife.config.SaTokenConfig;
import top.aiolife.core.exception.ExceptionHandle;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.docs.service.ApiSkill;
import top.aiolife.docs.service.DocumentationService;
import top.aiolife.membership.api.MembershipController;
import top.aiolife.membership.service.MembershipRecordWriteService;
import top.aiolife.record.api.CbtiAdminController;
import top.aiolife.record.api.DashboardController;
import top.aiolife.record.api.SysFileController;
import top.aiolife.record.api.TimeRecordController;
import top.aiolife.record.enums.AttachmentBizType;
import top.aiolife.record.notification.HomeCardReminderService;
import top.aiolife.record.pojo.entity.AttachmentEntity;
import top.aiolife.record.pojo.vo.DashboardCardVO;
import top.aiolife.record.service.DashboardService;
import top.aiolife.record.service.FileAccessService;
import top.aiolife.record.service.FilePreviewGuard;
import top.aiolife.record.service.IAttachmentService;
import top.aiolife.record.service.ICbtiService;
import top.aiolife.record.service.ITimeRecordService;
import top.aiolife.sso.api.ApiKeyController;
import top.aiolife.sso.interceptor.ApiKeyInterceptor;
import top.aiolife.sso.interceptor.SecondaryLockInterceptor;
import top.aiolife.sso.interceptor.UserLastActiveInterceptor;
import top.aiolife.sso.pojo.entity.ApiKeyEntity;
import top.aiolife.sso.service.AccountStatusGuard;
import top.aiolife.sso.service.IApiKeyLogService;
import top.aiolife.sso.service.IApiKeyService;
import top.aiolife.sso.service.SecondaryLockGuard;
import top.aiolife.sso.service.SecondaryLockMenuResolver;
import top.aiolife.sso.service.SecondaryLockPolicy;
import top.aiolife.sso.service.UserLastActiveStore;
import top.aiolife.sso.util.SecondaryLockSession;
import top.aiolife.wardrobe.api.WardrobeController;
import top.aiolife.wardrobe.pojo.query.WardrobeItemQuery;
import top.aiolife.wardrobe.pojo.req.WardrobeItemReq;
import top.aiolife.wardrobe.pojo.vo.WardrobeItemPageVO;
import top.aiolife.wardrobe.pojo.vo.WardrobeItemVO;
import top.aiolife.wardrobe.service.IWardrobeCategoryService;
import top.aiolife.wardrobe.service.IWardrobeItemService;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.argThat;
import static org.mockito.Mockito.description;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** 使用真实 MCP、springdoc、MVC 和鉴权链，隔离用户、数据库、文件存储和 Redis。 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        classes = ApiToolsIntegrationTest.App.class,
        properties = {
            "server.servlet.context-path=/api",
            "springdoc.api-docs.enabled=true",
            "spring.main.allow-bean-definition-overriding=true",
            "management.endpoint.mcpdrain.access=unrestricted"
        })
class ApiToolsIntegrationTest {
    @Configuration
    @EnableAutoConfiguration(
            exclude = {
                DataSourceAutoConfiguration.class,
                DataSourceTransactionManagerAutoConfiguration.class,
                SaTokenDaoForRedisTemplate.class
            })
    @ComponentScan({"top.aiolife.mcp", "top.aiolife.docs.mcp"})
    @Import({
        JsonConfig.class,
        CurrentUserConfig.class,
        QueryParamsConfig.class,
        OpenApiConfig.class,
        DocumentationService.class,
        ApiSkill.class,
        SaTokenConfig.class,
        ApiKeyInterceptor.class,
        SecondaryLockInterceptor.class,
        UserLastActiveInterceptor.class,
        SecondaryLockGuard.class,
        ExceptionHandle.class,
        WardrobeController.class,
        MembershipController.class,
        CbtiAdminController.class,
        TimeRecordController.class,
        SysFileController.class,
        DashboardController.class,
        ApiKeyController.class
    })
    static class App {
        @Bean
        @Primary
        SaTokenDao saTokenDao() {
            return new SaTokenDaoDefaultImpl();
        }
    }

    @LocalServerPort
    int port;

    @LocalManagementPort
    int managementPort;

    @MockitoBean
    IApiKeyService keys;

    @MockitoBean
    StpInterface roles;

    @MockitoBean
    IApiKeyLogService logs;

    @MockitoBean
    AccountStatusGuard accounts;

    @MockitoBean
    SecondaryLockMenuResolver menus;

    @MockitoBean
    UserLastActiveStore active;

    @MockitoBean
    RedisUtil redis;

    @MockitoBean
    IWardrobeItemService items;

    @MockitoBean
    IWardrobeCategoryService categories;

    @MockitoBean
    FileAccessService files;

    @MockitoBean
    IAttachmentService attachments;

    @MockitoBean
    FilePreviewGuard fileAccess;

    @MockitoBean
    ITimeRecordService timeRecords;

    @MockitoBean
    DashboardService dashboard;

    @MockitoBean
    HomeCardReminderService homeCards;

    @MockitoBean
    ICbtiService cbti;

    @MockitoBean
    MembershipRecordWriteService memberships;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @BeforeEach
    void setup() {
        var key = new ApiKeyEntity();
        key.setId(9L);
        key.setUserId(42L);
        when(keys.getByApiKey("ak-test")).thenReturn(key);
    }

    private JsonNode call(String name, Map<String, ?> input, boolean error) throws Exception {
        var params = Map.of(
                "_meta",
                Map.of(
                        "io.modelcontextprotocol/protocolVersion",
                        "2026-07-28",
                        "io.modelcontextprotocol/clientCapabilities",
                        Map.of()),
                "name",
                name,
                "arguments",
                input);
        var body = Map.of("jsonrpc", "2.0", "id", 1, "method", "tools/call", "params", params);
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/mcp"))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream")
                .header("MCP-Protocol-Version", "2026-07-28")
                .header("Mcp-Method", "tools/call")
                .header("Mcp-Name", name)
                .header("Authorization", "Bearer ak-test")
                .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)))
                .build();
        try (var client = HttpClient.newHttpClient()) {
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            var result = JSON.readTree(response.body()).path("result");
            assertEquals(error, result.path("isError").asBoolean(!error), response.body());
            var text = result.at("/content/0/text");
            return error ? text : JSON.readTree(text.asString());
        }
    }

    @Test
    void 通用查询只列出可见卡片且隐藏卡片不加载详情() throws Exception {
        var exercise = new DashboardCardVO();
        exercise.setType("EXERCISE");
        var hidden = new DashboardCardVO();
        hidden.setType("SHANBAY");
        when(homeCards.visibleTypes(42L)).thenReturn(List.of("EXERCISE"));
        when(dashboard.listCards(42L)).thenReturn(List.of(hidden, exercise));
        var cards = call("api_query", Map.of("operationId", "get_dashboard_tasks"), false);
        assertEquals(1, cards.size());
        assertEquals("EXERCISE", cards.at("/0/type").asString());
        var detail = "get_dashboard_card_type";
        call("api_query", Map.of("operationId", detail, "path", Map.of("type", "SHANBAY")), true);
        verify(dashboard, never()).getCard(42L, "SHANBAY");
        when(homeCards.isVisible(42L, "EXERCISE")).thenReturn(true);
        when(dashboard.getCard(42L, "EXERCISE")).thenReturn(exercise);
        var card = call("api_query", Map.of("operationId", detail, "path", Map.of("type", "EXERCISE")), false);
        assertEquals("EXERCISE", card.path("type").asString());
    }

    @Test
    void 逐步发现并按鉴权用户查询() throws Exception {
        assertFalse(call("api_search", Map.of(), false).path("modules").isEmpty());
        var summary = call("api_search", Map.of("keyword", "衣物列表"), false).at("/items/0");
        assertEquals("api_query", summary.path("tool").asString());
        assertFalse(summary.has("definition"));
        var id = Map.of("operationId", summary.path("operationId").asString());
        assertEquals(1, call("api_describe", id, false).at("/definition/paths").size());
        var item = new WardrobeItemVO();
        item.setId(9007199254740993L);
        var query = new WardrobeItemQuery();
        query.setKeyword("黑色");
        var page = new WardrobeItemPageVO();
        page.setItems(List.of(item));
        page.setTotal(1L);
        when(items.listItems(42L, query)).thenReturn(page);
        var result = call(
                "api_query", Map.of("operationId", id.get("operationId"), "query", Map.of("keyword", "黑色")), false);
        assertEquals("9007199254740993", result.at("/items/0/id").stringValue());
        verify(items).listItems(42L, query);
    }

    @Test
    void 上传接口描述列出已登记的业务类型和用途() throws Exception {
        var detail = call("api_describe", Map.of("operationId", "post_file_upload"), false);
        var parameters = detail.at("/definition/paths/~1file~1upload/post/parameters");
        var parameter = StreamSupport.stream(parameters.spliterator(), false)
                .filter(item -> "bizType".equals(item.path("name").asString()))
                .findFirst()
                .orElseThrow();
        var values = StreamSupport.stream(parameter.at("/schema/enum").spliterator(), false)
                .map(JsonNode::asString)
                .collect(Collectors.toSet());
        var expected = java.util.Arrays.stream(AttachmentBizType.values())
                .filter(type -> type != AttachmentBizType.CBTI_PERSONALITY)
                .map(AttachmentBizType::getBizType)
                .collect(Collectors.toSet());
        assertEquals(expected, values);
        var description = parameter.path("description").asString();
        for (var value : expected) {
            assertTrue(description.contains(value), value);
            SecondaryLockPolicy.attachmentMenu(value);
        }
        assertTrue(description.contains("wardrobe_item_cover（衣物图片）"));
        assertTrue(description.contains("仅管理员"));
        assertTrue(description.contains("CBTI 管理上传接口"));
        assertTrue(description.contains("业务接口绑定"));
    }

    @Test
    void 更新保留零和显式清空() throws Exception {
        var body = new HashMap<String, Object>();
        body.put("isPinned", 0);
        body.put("remark", null);
        var input = Map.of("operationId", "put_wardrobe_items_id", "path", Map.of("id", "101"), "body", body);
        call("api_query", input, true);
        call("api_write", input, false);
        var capture = ArgumentCaptor.forClass(WardrobeItemReq.class);
        verify(items).updateItem(eq(42L), capture.capture());
        assertEquals(101L, capture.getValue().getId());
        assertEquals(0, capture.getValue().getIsPinned());
        assertTrue(capture.getValue().hasField("remark"));
        assertFalse(capture.getValue().hasField("name"));
    }

    @Test
    void 拒绝未知字段非法参数和二级锁() throws Exception {
        for (var body : List.of(Map.of("userId", "1"), Map.of("categoryId", 100), Map.of("isPinned", 5))) {
            call(
                    "api_write",
                    Map.of("operationId", "put_wardrobe_items_id", "path", Map.of("id", "101"), "body", body),
                    true);
        }
        call("api_query", Map.of("operationId", "get_wardrobe_items", "headers", Map.of()), true);
        call("api_query", Map.of("operationId", "get_wardrobe_items_id", "path", Map.of("id", 1)), true);
        when(menus.findMatchedPaths(42L, "/wardrobe/items")).thenReturn(Set.of("/wardrobe"));
        var denial = JSON.readTree(call("api_query", Map.of("operationId", "get_wardrobe_items"), true)
                .asString());
        assertEquals(2001, denial.path("code").asInt());
        assertEquals("/wardrobe", denial.at("/data/menuPath").asString());
        verifyNoInteractions(items);
    }

    @Test
    void 非管理员无法发现或调用管理操作且模板不得命中其他方法() throws Exception {
        var admin = Map.of("operationId", "get_cbti_admin_personalities");
        assertTrue(call("api_search", Map.of("keyword", admin.get("operationId")), false)
                .path("items")
                .isEmpty());
        call("api_describe", admin, true);
        call("api_query", admin, true);
        call("api_query", Map.of("operationId", "get_membership_id", "path", Map.of("id", "stats")), true);
        verifyNoInteractions(cbti, memberships);
    }

    @Test
    void 两种角色均隐藏无法执行的操作且直接传入标识也拒绝() throws Exception {
        for (var role : List.of("user", "admin")) {
            when(roles.getRoleList(any(), any())).thenReturn(List.of(role));
            var modules = call("api_search", Map.of(), false).path("modules");
            assertFalse(modules.isEmpty());
            for (var module : modules) {
                var id = module.path("id").asString();
                assertNotEquals("mcp", id);
                assertNotEquals("sso", id);
                var page = call("api_search", Map.of("module", id, "pageSize", 1), false);
                assertEquals(module.path("count").asInt(), page.path("total").asInt());
                assertEquals(1, page.path("items").size());
            }
            var first = call("api_search", Map.of("keyword", "get_", "pageSize", 1), false);
            assertEquals("api_query", first.at("/items/0/tool").asString());
            var management = call("api_search", Map.of("keyword", "get_cbti_admin_personalities"), false);
            assertEquals(role.equals("admin") ? 1 : 0, management.path("total").asInt());
            for (var id : List.of("get_api_key_list", "post_mcp_tools_call")) {
                var result = call("api_search", Map.of("keyword", id), false);
                assertEquals(0, result.path("total").asInt());
                assertTrue(result.path("items").isEmpty());
                var input = Map.of("operationId", id);
                assertEquals("未找到可用的操作", call("api_describe", input, true).asString());
                assertEquals(
                        "未找到可用的操作",
                        call(id.startsWith("get_") ? "api_query" : "api_write", input, true)
                                .asString());
            }
        }
    }

    @Test
    void 蓝绿切换只结束监听并允许同会话的工具执行完毕() throws Exception {
        var started = new CountDownLatch(1);
        var finish = new CountDownLatch(1);
        when(homeCards.visibleTypes(42L)).thenReturn(List.of("EXERCISE"));
        when(dashboard.listCards(42L)).thenAnswer(invocation -> {
            started.countDown();
            assertTrue(finish.await(10, TimeUnit.SECONDS));
            return List.of();
        });
        var mcp = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/mcp"))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer ak-test")
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream");
        var drain = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + managementPort + "/actuator/mcpdrain"))
                .timeout(Duration.ofSeconds(3))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{}"))
                .build();
        var text = HttpResponse.BodyHandlers.ofString();
        try (var client = HttpClient.newHttpClient()) {
            var init = client.send(
                    mcp.POST(HttpRequest.BodyPublishers.ofString("""
                    {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18",
                     "capabilities":{},"clientInfo":{"name":"test","version":"1"}}}
                    """)).build(), text);
            assertEquals(200, init.statusCode(), init.body());
            mcp.header(
                            "Mcp-Session-Id",
                            init.headers().firstValue("Mcp-Session-Id").orElseThrow())
                    .header("MCP-Protocol-Version", "2025-06-18");
            var initialized = mcp.POST(HttpRequest.BodyPublishers.ofString("""
                    {"jsonrpc":"2.0","method":"notifications/initialized","params":{}}
                    """)).build();
            assertEquals(202, client.send(initialized, text).statusCode());
            var listen =
                    mcp.copy().setHeader("Accept", "text/event-stream").GET().build();
            var stream = client.sendAsync(listen, text);
            var tool = client.sendAsync(
                    mcp.POST(HttpRequest.BodyPublishers.ofString("""
                    {"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"api_query",
                     "arguments":{"operationId":"get_dashboard_tasks"}}}
                    """)).build(), text);
            try {
                assertTrue(started.await(10, TimeUnit.SECONDS));
                await().atMost(Duration.ofSeconds(4)).until(() -> {
                    var response = client.send(drain, text);
                    assertEquals(200, response.statusCode(), response.body());
                    return "1".equals(response.body());
                });
                var closed = stream.get(3, TimeUnit.SECONDS);
                assertEquals(200, closed.statusCode());
                assertTrue(closed.headers()
                        .firstValue("Content-Type")
                        .orElseThrow()
                        .startsWith("text/event-stream"));
                assertEquals("0", client.send(drain, text).body());
                assertFalse(tool.isDone());
            } finally {
                finish.countDown();
            }
            var result = tool.get(5, TimeUnit.SECONDS);
            assertEquals(200, result.statusCode(), result.body());
            assertTrue(result.body().contains("\"isError\":false"), result.body());
            assertEquals(2, client.send(mcp.DELETE().build(), text).statusCode() / 100);
        }
    }

    @Test
    void 旧协议仅继承当前已解锁的登录会话() throws Exception {
        var login = StpUtil.getStpLogic().createLoginSession(42L);
        when(menus.findMatchedPaths(42L, "/wardrobe/items")).thenReturn(Set.of("/wardrobe"));
        var key = SecondaryLockSession.unlockKey(42L, SecondaryLockSession.hash(login), "/wardrobe");
        when(redis.hasKey(key)).thenReturn(true);
        var transport = HttpClientStreamableHttpTransport.builder("http://localhost:" + port)
                .endpoint("/api/mcp")
                .addHttpRequestCustomizer(
                        (builder, method, uri, body, context) -> builder.header("Authorization", "Bearer " + login))
                .build();
        var client = McpClient.sync(transport).build();
        try {
            client.initialize();
            var tools = client.listTools().tools().stream()
                    .filter(t -> t.name().startsWith("api_"))
                    .toList();
            assertEquals(4, tools.size());
            var args = Map.<String, Object>of("operationId", "get_wardrobe_items");
            var request = new McpSchema.CallToolRequest("api_query", args, null);
            var result = client.callTool(request);
            assertFalse(result.isError(), result.toString());
            verify(redis).hasKey(key);
            call("api_query", args, true);
            when(redis.hasKey(key)).thenReturn(false);
            assertTrue(client.callTool(request).isError());
            verify(items, times(1)).listItems(42L, new WardrobeItemQuery());
        } finally {
            client.closeGracefully();
            StpUtil.getStpLogic().logoutByTokenValue(login);
        }
    }

    @Test
    void 附件按所属业务检查二级锁并隔离响应() throws Exception {
        var id = "11111111-2222-4333-8444-555555555555";
        var attachment = new AttachmentEntity();
        attachment.setBizType("wardrobe_item_cover");
        when(attachments.getByKey(id)).thenReturn(attachment);
        doAnswer(call -> {
                    var response = call.getArgument(2, jakarta.servlet.http.HttpServletResponse.class);
                    response.setContentType("image/png");
                    response.getOutputStream().write(new byte[] {1, 2});
                    return null;
                })
                .when(files)
                .write(eq(id), eq(true), any());
        var input = Map.of("operationId", "get_file_download_id", "path", Map.of("id", id));
        var identity = new FilePreviewGuard.Identity(42L);
        when(fileAccess.resolveIdentity()).thenReturn(identity);
        when(fileAccess.check(attachment, identity))
                .thenReturn(FilePreviewGuard.AccessDecision.FORBIDDEN, FilePreviewGuard.AccessDecision.ALLOW);
        assertEquals("文件不可用", call("api_query", input, true).asString());
        assertEquals("AQI=", call("api_query", input, false).path("base64").asString());
        when(menus.findLockedMenus(42L, Set.of("/wardrobe"))).thenReturn(Set.of("/wardrobe"));
        call("api_query", input, true);
        verify(files, times(1)).write(eq(id), eq(true), any());
        verifyNoInteractions(active);
    }

    @Test
    void 时迹使用原有日期绑定并校验关联运动锁() throws Exception {
        var input = Map.of("operationId", "get_timeRecord_query", "query", Map.of("date", "2026-05-01"));
        call("api_query", input, false);
        when(menus.findLockedMenus(42L, Set.of("/record/exercise"))).thenReturn(Set.of("/record/exercise"));
        var denied = call("api_query", input, true);
        assertEquals(
                "/record/exercise",
                JSON.readTree(denied.asString()).at("/data/menuPath").asString());
        verify(timeRecords, times(1)).queryDay(42L, java.time.LocalDate.of(2026, 5, 1));
    }

    @Test
    void 调试入口也校验身份和最终业务锁() throws Exception {
        var body = Map.of(
                "name",
                "api_write",
                "arguments",
                Map.of("operationId", "delete_wardrobe_items_id", "path", Map.of("id", "9")));
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/mcp/tools/call"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)));
        try (var client = HttpClient.newHttpClient()) {
            var handler = HttpResponse.BodyHandlers.ofString();
            assertEquals(401, client.send(request.build(), handler).statusCode());
            request.header("Authorization", "Bearer ak-test");
            when(menus.findMatchedPaths(42L, "/wardrobe/items/9")).thenReturn(Set.of("/wardrobe"));
            var denied = JSON.readTree(client.send(request.build(), handler).body());
            assertTrue(denied.at("/data/isError").asBoolean(), denied.toString());
            assertEquals(
                    2001,
                    JSON.readTree(denied.at("/data/content/0/text").asString())
                            .path("code")
                            .asInt());
            verifyNoInteractions(items);
            when(menus.findMatchedPaths(42L, "/wardrobe/items/9")).thenReturn(Set.of());
            var allowed = JSON.readTree(client.send(request.build(), handler).body());
            assertFalse(allowed.at("/data/isError").asBoolean(true), allowed.toString());
            verify(items).removeItem(9L, 42L);
        }
    }

    @Test
    void 上传仍由原文件服务接收() throws Exception {
        call(
                "api_write",
                Map.of(
                        "operationId",
                        "post_file_upload",
                        "query",
                        Map.of("bizType", "wardrobe_item_cover"),
                        "file",
                        Map.of("name", "test.png", "contentType", "image/png", "base64", "AQI=")),
                false);
        verify(files).upload(argThat(file -> file.getSize() == 2), eq("wardrobe_item_cover"));
    }
}
