package top.aiolife.record.mcp;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.context.SaTokenContextForThreadLocal;
import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.dao.SaTokenDaoDefaultImpl;
import cn.dev33.satoken.dao.SaTokenDaoForRedisTemplate;
import cn.dev33.satoken.stp.StpLogic;
import cn.dev33.satoken.stp.StpUtil;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema;
import java.lang.reflect.Proxy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.config.JsonConfig;
import top.aiolife.docs.service.ApiSkill;
import top.aiolife.mcp.auth.McpSaTokenScope;
import top.aiolife.record.api.MovieController;
import top.aiolife.record.api.ReadRecordController;
import top.aiolife.record.mapper.IBVideoMapper;
import top.aiolife.record.notification.HomeCardReminderService;
import top.aiolife.record.pojo.req.TaskStateReq;
import top.aiolife.record.pojo.req.TimeRecordReq;
import top.aiolife.record.pojo.vo.TaskVO;
import top.aiolife.record.pojo.vo.TimeRecordDateRangeVO;
import top.aiolife.record.service.GoalCycleService;
import top.aiolife.record.service.IAnniversaryRecordService;
import top.aiolife.record.service.IGoalService;
import top.aiolife.record.service.IMovieService;
import top.aiolife.record.service.IReadRecordService;
import top.aiolife.record.service.ITaskService;
import top.aiolife.record.service.ITimeRecordService;
import top.aiolife.record.service.ITimeTrackerCategoryService;
import top.aiolife.record.service.ThoughtCreationService;
import top.aiolife.sso.service.SecondaryLockGuard;
import top.aiolife.sso.util.SecondaryLockSession;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        classes = RecordMcpE2ETest.MinimalTestApp.class,
        properties = {"spring.main.allow-bean-definition-overriding=true", "server.servlet.context-path=/"})
public class RecordMcpE2ETest {

    @LocalServerPort
    private int port;

    @Autowired
    private ITaskService taskService;

    @Autowired
    private ITimeRecordService timeRecordService;

    @Autowired
    private SecondaryLockGuard secondaryLockGuard;

    private McpSyncClient mcpClient;
    private StpLogic originalStpLogic;
    private SaTokenContext originalSaTokenContext;

    @Configuration
    @EnableAutoConfiguration(
            exclude = {
                DataSourceAutoConfiguration.class,
                DataSourceTransactionManagerAutoConfiguration.class,
                SaTokenDaoForRedisTemplate.class
            })
    @ComponentScan(
            basePackages = {"top.aiolife.mcp", "top.aiolife.record.mcp"},
            excludeFilters = {
                @ComponentScan.Filter(
                        type = FilterType.ASSIGNABLE_TYPE,
                        classes = {McpSaTokenScope.class}),
                @ComponentScan.Filter(type = FilterType.REGEX, pattern = "top\\.aiolife\\.sso\\..*")
            })
    @Import({JsonConfig.class, ApiSkill.class})
    static class MinimalTestApp {
        @Bean
        public SecondaryLockGuard secondaryLockGuard() {
            return Mockito.mock(SecondaryLockGuard.class);
        }

        @Bean
        @Primary
        public SaTokenDao saTokenDao() {
            return new SaTokenDaoDefaultImpl();
        }

        @Bean
        @Primary
        public ITimeRecordService timeRecordService() {
            var service = Mockito.mock(ITimeRecordService.class);
            Mockito.when(service.queryByDateRangeForAI(Mockito.anyLong(), Mockito.any(), Mockito.any()))
                    .thenAnswer(call -> {
                        TimeRecordDateRangeVO vo = new TimeRecordDateRangeVO();
                        vo.setId("999");
                        vo.setDescription("完成开发与回归验证");
                        return Collections.singletonList(vo);
                    });
            Mockito.when(service.findLatestEndMinute(Mockito.anyLong(), Mockito.any()))
                    .thenReturn(60);
            Mockito.when(service.saveTimeRecord(Mockito.anyLong(), Mockito.any()))
                    .thenReturn("2099999999999999999");
            return service;
        }

        @Bean
        public HomeCardReminderService homeCardReminderService() {
            return Mockito.mock(HomeCardReminderService.class);
        }

        @Bean
        @Primary
        public ThoughtCreationService thoughtCreationService() {
            return Mockito.mock(ThoughtCreationService.class);
        }

        @Bean
        @Primary
        public ITimeTrackerCategoryService timeTrackerCategoryService() {
            return Mockito.mock(ITimeTrackerCategoryService.class);
        }

        @Bean
        @Primary
        public MovieController movieController() {
            return new MovieController(null, null);
        }

        @Bean
        @Primary
        public ReadRecordController readRecordController() {
            return new ReadRecordController(null);
        }

        @Bean
        @Primary
        public ITaskService taskService() {
            return Mockito.mock(ITaskService.class);
        }

        @Bean
        @Primary
        public IMovieService movieService() {
            return (IMovieService) Proxy.newProxyInstance(
                    IMovieService.class.getClassLoader(), new Class[] {IMovieService.class}, (p, m, a) -> null);
        }

        @Bean
        @Primary
        public IReadRecordService readRecordService() {
            return (IReadRecordService) Proxy.newProxyInstance(
                    IReadRecordService.class.getClassLoader(),
                    new Class[] {IReadRecordService.class},
                    (p, m, a) -> null);
        }

        @Bean
        @Primary
        public IAnniversaryRecordService anniversaryRecordService() {
            return (IAnniversaryRecordService) Proxy.newProxyInstance(
                    IAnniversaryRecordService.class.getClassLoader(),
                    new Class[] {IAnniversaryRecordService.class},
                    (p, m, a) -> null);
        }

        @Bean
        public GoalCycleService goalCycleService() {
            return Mockito.mock(GoalCycleService.class);
        }

        @Bean
        @Primary
        public IGoalService goalService() {
            return (IGoalService) Proxy.newProxyInstance(
                    IGoalService.class.getClassLoader(), new Class[] {IGoalService.class}, (p, m, a) -> null);
        }

        @Bean
        @Primary
        public IBVideoMapper bVideoMapper() {
            return (IBVideoMapper) Proxy.newProxyInstance(
                    IBVideoMapper.class.getClassLoader(), new Class[] {IBVideoMapper.class}, (p, m, a) -> null);
        }
    }

    @BeforeEach
    void setUp() {
        Mockito.reset(taskService, secondaryLockGuard);
        originalStpLogic = StpUtil.getStpLogic();
        // Spring 可能复用测试上下文，但 SaManager 的全局状态会被其他测试替换。
        originalSaTokenContext = SaManager.getSaTokenContext();
        SaManager.setSaTokenContext(new SaTokenContextForThreadLocal());
        // 只模拟 HTTP 入口的登录结果。工作线程通过真实的身份切换读取用户 ID。
        StpLogic mockLogic = new StpLogic("login") {
            @Override
            public Object getLoginIdDefaultNull() {
                return isSwitch() ? super.getLoginIdDefaultNull() : 1L;
            }

            @Override
            public String getTokenValue() {
                return isSwitch() ? null : "mcp-login-session";
            }
        };
        StpUtil.setStpLogic(mockLogic);

        String url = "http://localhost:" + port + "/mcp";
        HttpClientStreamableHttpTransport transport =
                HttpClientStreamableHttpTransport.builder(url).build();
        mcpClient =
                McpClient.sync(transport).requestTimeout(Duration.ofSeconds(10)).build();
    }

    @AfterEach
    void tearDown() {
        try {
            if (mcpClient != null) {
                mcpClient.closeGracefully();
            }
        } finally {
            // StpUtil 是全局状态，不能让 MCP 的测试身份影响后续真实鉴权测试。
            StpUtil.setStpLogic(originalStpLogic);
            SaManager.setSaTokenContext(originalSaTokenContext);
        }
    }

    private McpSchema.CallToolResult callTool(String name, Map<String, Object> arguments) {
        return mcpClient.callTool(new McpSchema.CallToolRequest(name, arguments, null));
    }

    private static final String SKILL_URI = "skill://aio-life-api/SKILL.md";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private JsonNode modern(String method, Map<String, Object> params) throws Exception {
        var arguments = new HashMap<>(params);
        arguments.put(
                "_meta",
                Map.of(
                        "io.modelcontextprotocol/protocolVersion",
                        "2026-07-28",
                        "io.modelcontextprotocol/clientCapabilities",
                        Map.of(),
                        "io.modelcontextprotocol/clientInfo",
                        Map.of("name", "test", "version", "1.0")));
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/mcp"))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream")
                .header("MCP-Protocol-Version", "2026-07-28")
                .header("Mcp-Method", method);
        if (params.containsKey("uri")) {
            request.header("Mcp-Name", (String) params.get("uri"));
        }
        if (params.containsKey("name")) {
            request.header("Mcp-Name", (String) params.get("name"));
        }
        var body = Map.of("jsonrpc", "2.0", "method", method, "params", arguments, "id", 17);
        try (var client = HttpClient.newHttpClient()) {
            var response = client.send(
                    request.POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            assertTrue(response.headers().firstValue("Mcp-Session-Id").isEmpty());
            JsonNode rpc = JSON.readTree(response.body());
            assertEquals(17, rpc.path("id").asInt(), response.body());
            if (rpc.has("result")) {
                assertEquals(200, response.statusCode());
                assertEquals("complete", rpc.at("/result/resultType").asString(), response.body());
            }
            return rpc;
        }
    }

    @Test
    void 新协议发现技能并校验清单摘要与资源原文() throws Exception {
        JsonNode discover = modern("server/discover", Map.of()).path("result");
        assertEquals("2026-07-28", discover.at("/supportedVersions/0").asString());
        assertTrue(discover.at("/capabilities/extensions/io.modelcontextprotocol~1skills")
                .isObject());
        assertTrue(discover.at("/capabilities/resources").isObject());
        assertTrue(discover.at("/capabilities/tools").isObject());
        JsonNode list = modern("skills/list", Map.of()).path("result");
        JsonNode get = modern("skills/get", Map.of("uri", SKILL_URI)).path("result");
        JsonNode read = modern("resources/read", Map.of("uri", SKILL_URI)).path("result");
        for (JsonNode result : List.of(list, get, read)) {
            assertTrue(result.path("ttlMs").isIntegralNumber());
            assertEquals("private", result.path("cacheScope").asString());
        }
        JsonNode skill = list.at("/skills/0");
        assertEquals(1, list.path("skills").size());
        assertEquals(skill, get.path("skill"));
        assertEquals(SKILL_URI, skill.path("uri").asString());
        assertEquals("aio-life-api", skill.at("/frontmatter/name").asString());
        assertFalse(list.toString().contains("# AIO Life 接口调用"));
        var resource = modern("resources/list", Map.of()).at("/result/resources/0");
        assertEquals(SKILL_URI, resource.path("uri").asString());
        assertEquals("text/markdown", resource.path("mimeType").asString());
        assertEquals(skill.at("/frontmatter/description"), resource.path("description"));
        byte[] bytes = new ClassPathResource(ApiSkill.PATH).getContentAsByteArray();
        assertEquals(SKILL_URI, read.at("/contents/0/uri").asString());
        assertArrayEquals(bytes, read.at("/contents/0/text").asString().getBytes(StandardCharsets.UTF_8));
        assertEquals(SKILL_URI, skill.at("/resources/0/uri").asString());
        assertEquals(bytes.length, skill.at("/resources/0/size").asInt());
        assertEquals(
                "sha256:"
                        + HexFormat.of()
                                .formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)),
                skill.at("/resources/0/digest").asString());
    }

    @Test
    void 未知技能或资源拒绝读取() throws Exception {
        for (String method : List.of("skills/get", "resources/read")) {
            assertEquals(
                    -32602,
                    modern(method, Map.of("uri", "skill://other/SKILL.md"))
                            .at("/error/code")
                            .asInt());
        }
        assertEquals(-32602, modern("skills/get", Map.of()).at("/error/code").asInt());
        assertEquals(
                -32602,
                modern("skills/list", Map.of("cursor", "invalid"))
                        .at("/error/code")
                        .asInt());
    }

    @Test
    void 旧协议资源和只支持工具的客户端均能读取同一份技能() throws Exception {
        var init = mcpClient.initialize();
        assertTrue(init.instructions().contains(SKILL_URI));
        var resource = mcpClient.listResources().resources().getFirst();
        assertEquals(SKILL_URI, resource.uri());
        var expected = new ClassPathResource(ApiSkill.PATH).getContentAsString(StandardCharsets.UTF_8);
        var contents = mcpClient.readResource(resource).contents().getFirst();
        assertEquals(expected, ((McpSchema.TextResourceContents) contents).text());
        var tool = callTool("aio_life_skill", Map.of());
        assertFalse(tool.isError());
        assertEquals(expected, ((McpSchema.TextContent) tool.content().getFirst()).text());
        assertEquals(
                expected,
                modern("tools/call", Map.of("name", "aio_life_skill"))
                        .at("/result/content/0/text")
                        .asString());
    }

    @Test
    void 新协议保留业务工具及用户身份与二级锁() throws Exception {
        mcpClient.initialize();
        JsonNode tools = modern("tools/list", Map.of()).at("/result/tools");
        var definitions = new HashMap<String, JsonNode>();
        tools.forEach(tool -> {
            String name = tool.path("name").asString();
            if ("aio_life_skill".equals(name)) {
                assertTrue(tool.at("/annotations/readOnlyHint").asBoolean());
            }
            definitions.put(name, tool.path("inputSchema"));
        });
        assertTrue(definitions.containsKey("aio_life_skill"));
        assertTrue(definitions.containsKey("dashboard_pending_reminders"));
        var legacy = mcpClient.listTools().tools();
        assertEquals(legacy.size(), definitions.size());
        for (var tool : legacy) {
            assertEquals(JSON.valueToTree(tool.inputSchema()), definitions.get(tool.name()), tool.name());
        }
        String name = "time_record_queryByDateRange";
        var params = Map.<String, Object>of(
                "name", name, "arguments", Map.of("startDate", "2026-05-01", "endDate", "2026-05-07"));
        Mockito.doAnswer(call -> {
                    assertEquals(1L, StpUtil.getLoginIdAsLong());
                    assertEquals(SecondaryLockSession.hash("mcp-login-session"), SecondaryLockSession.currentHash());
                    return null;
                })
                .doThrow(new IllegalStateException("需要二级密码验证"))
                .when(secondaryLockGuard)
                .checkTool(name);
        var result = modern("tools/call", params).path("result");
        assertFalse(result.path("isError").asBoolean());
        assertTrue(result.at("/content/0/text").asString().contains("完成开发与回归验证"));
        var locked = modern("tools/call", params).path("result");
        assertTrue(locked.path("isError").asBoolean());
        assertEquals("需要二级密码验证", locked.at("/content/0/text").asString());
        var invalid = modern(
                "tools/call",
                Map.of("name", "task_update", "arguments", Map.of("id", 123, "version", 0, "title", "test")));
        assertTrue(invalid.at("/result/isError").asBoolean());
        Mockito.verifyNoInteractions(taskService);
    }

    @Test
    void testMcpServerInitialization() {
        McpSchema.InitializeResult result = mcpClient.initialize();
        assertNotNull(result);
        assertEquals("aio-life-server-mcp", result.serverInfo().name());

        McpSchema.ListToolsResult toolsResult = mcpClient.listTools();
        assertNotNull(toolsResult);
        assertTrue(toolsResult.tools().size() > 0, "MCP Server 应该注册了工具");
        McpSchema.Tool updateTool = toolsResult.tools().stream()
                .filter(tool -> tool.name().equals("task_update"))
                .findFirst()
                .orElseThrow();
        Map<?, ?> idSchema = (Map<?, ?>) ((Map<?, ?>) updateTool.inputSchema().get("properties")).get("id");
        assertEquals("string", idSchema.get("type"), "任务ID必须使用字符串传输");
    }

    @Test
    void toolSchemaAndValidationRejectMissingContentAndInvalidPriority() {
        mcpClient.initialize();
        var tools = mcpClient.listTools().tools();
        for (String name : List.of("goal_progress_update", "task_save", "task_update")) {
            var tool = tools.stream()
                    .filter(value -> value.name().equals(name))
                    .findFirst()
                    .orElseThrow();
            String id = name.equals("goal_progress_update") ? "goalId" : name.equals("task_save") ? "projectId" : "id";
            var required = (List<?>) tool.inputSchema().get("required");
            assertEquals(!name.equals("task_save"), required.contains(id));
            if (name.equals("task_save")) {
                assertTrue(required.contains("title"));
            }
            if (name.equals("task_update")) {
                assertTrue(required.contains("version"));
            }
            Map<?, ?> schema = (Map<?, ?>) ((Map<?, ?>) tool.inputSchema().get("properties")).get(id);
            assertEquals("string", schema.get("type"));
            assertEquals("^[1-9][0-9]*$", schema.get("pattern"));
        }
        var thought = callTool("thought_save", Map.of());
        assertTrue(thought.isError());
        assertTrue(((McpSchema.TextContent) thought.content().getFirst()).text().contains("content"));
        var priority = callTool("task_save", Map.of("projectId", "9007199254740993", "title", "模拟待办", "priority", 3));
        assertTrue(priority.isError());
        assertTrue(
                ((McpSchema.TextContent) priority.content().getFirst()).text().contains("priority"));
        var numericId = callTool("task_update", Map.of("id", 9007199254740993L, "version", 0, "status", 2));
        assertTrue(numericId.isError());
        for (var args : List.of(
                Map.<String, Object>of("id", "1", "version", 0),
                Map.<String, Object>of("id", "1", "priority", 0),
                Map.<String, Object>of("id", "1", "version", 0, "status", 3),
                Map.<String, Object>of("id", "1", "version", 0, "isStarred", 2))) {
            assertTrue(callTool("task_update", args).isError());
        }
        Mockito.verifyNoInteractions(taskService);
    }

    @Test
    void testTaskUpdate_协议调用保留大整数和零值() {
        TaskVO task = new TaskVO();
        task.setId(2112457917496135682L);
        task.setVersion(1);
        task.setPlannedDate(LocalDate.of(2026, 11, 21));
        task.setStartTime(LocalDateTime.of(2026, 11, 21, 8, 30));
        Mockito.when(taskService.state(Mockito.eq(1L), Mockito.eq(task.getId()), Mockito.any()))
                .thenReturn(task);
        mcpClient.initialize();
        var result =
                callTool("task_update", Map.of("id", "2112457917496135682", "version", 0, "isStarred", 0, "status", 0));

        assertFalse(result.isError());
        String content = ((McpSchema.TextContent) result.content().getFirst()).text();
        var json = JsonConfig.apiMapper().readTree(content);
        assertEquals("2112457917496135682", json.path("id").stringValue());
        assertTrue(json.path("version").isIntegralNumber());
        assertEquals(1, json.path("version").intValue());
        assertEquals("2026-11-21", json.path("plannedDate").stringValue());
        assertEquals("2026-11-21 08:30:00", json.path("startTime").stringValue());
        var captured = ArgumentCaptor.forClass(TaskStateReq.class);
        Mockito.verify(taskService).state(Mockito.eq(1L), Mockito.eq(task.getId()), captured.capture());
        assertEquals(0, captured.getValue().getVersion());
        assertEquals(0, captured.getValue().getIsStarred());
        assertEquals(0, captured.getValue().getStatus());
    }

    @Test
    void testTaskUpdate_更新失败返回协议错误() {
        Mockito.when(taskService.state(Mockito.anyLong(), Mockito.anyLong(), Mockito.any()))
                .thenThrow(new IllegalArgumentException("任务不存在或无权限"));
        mcpClient.initialize();
        var result = callTool("task_update", Map.of("id", "2112457917496135682", "version", 0, "isStarred", 1));

        assertTrue(result.isError());
        assertTrue(((McpSchema.TextContent) result.content().getFirst()).text().contains("无权限"));
    }

    @Test
    void testCallTimeRecordSaveTool() {
        Mockito.doAnswer(call -> {
                    assertTrue(StpUtil.isSwitch());
                    assertEquals(1L, StpUtil.getLoginIdAsLong());
                    assertEquals(SecondaryLockSession.hash("mcp-login-session"), SecondaryLockSession.currentHash());
                    return null;
                })
                .when(secondaryLockGuard)
                .checkTool("time_record_save");
        mcpClient.initialize();

        McpSchema.CallToolResult result = callTool(
                "time_record_save",
                Map.of("date", "2026-05-21", "title", "Test", "startMinute", 600, "endMinute", 659));

        assertNotNull(result);
        if (result.isError()) {
            System.out.println("Call tool error: " + result.content());
        }
        assertFalse(result.isError());
        Mockito.verify(secondaryLockGuard).checkTool("time_record_save");
        McpSchema.TextContent content = (McpSchema.TextContent) result.content().get(0);
        assertTrue(content.text().contains("保存成功") || content.text().contains("true"));
    }

    @Test
    void testTimeRecordUpdate_协议发现及部分更新() {
        Mockito.clearInvocations(timeRecordService);
        mcpClient.initialize();
        var tool = mcpClient.listTools().tools().stream()
                .filter(value -> value.name().equals("time_record_update"))
                .findFirst()
                .orElseThrow();
        assertEquals(List.of("id"), tool.inputSchema().get("required"));
        Map<?, ?> properties = assertInstanceOf(Map.class, tool.inputSchema().get("properties"));
        Map<?, ?> idSchema = assertInstanceOf(Map.class, properties.get("id"));
        assertEquals("string", idSchema.get("type"));

        var result = callTool(
                tool.name(),
                Map.of("id", "9007199254740993", "date", "2026-11-21", "startMinute", 0, "description", ""));

        assertFalse(result.isError(), () -> result.content().toString());
        assertEquals("true", ((McpSchema.TextContent) result.content().getFirst()).text());
        Mockito.verify(secondaryLockGuard).checkTool(tool.name());
        var captured = ArgumentCaptor.forClass(TimeRecordReq.class);
        Mockito.verify(timeRecordService).updateTimeRecordFields(Mockito.eq(1L), captured.capture());
        var update = captured.getValue();
        assertEquals("9007199254740993", update.getId());
        assertEquals(LocalDate.of(2026, 11, 21), update.getDate());
        assertEquals(0, update.getStartMinute());
        assertNull(update.getEndMinute());
        assertEquals("", update.getDescription());
    }

    @Test
    void testTimeRecordUpdate_拒绝无效参数及无修改字段() {
        Mockito.clearInvocations(timeRecordService);
        mcpClient.initialize();
        String id = "9007199254740993";
        var nullMinute = new HashMap<String, Object>();
        nullMinute.put("id", id);
        nullMinute.put("startMinute", null);
        nullMinute.put("title", "通勤");
        for (Map<String, Object> arguments : List.<Map<String, Object>>of(
                nullMinute,
                Map.of("title", "通勤"),
                Map.of("id", 9007199254740993L, "title", "通勤"),
                Map.of("id", id),
                Map.of("id", id, "startMinute", -1),
                Map.of("id", id, "endMinute", 1440),
                Map.of("id", id, "startMinute", 0.5),
                Map.of("id", id, "endMinute", "599"),
                Map.of("id", id, "categoryId", "9223372036854775808"),
                Map.of("id", id, "date", "2026-02-30"),
                Map.of("id", id, "exercises", List.of()))) {
            var result = callTool("time_record_update", arguments);
            assertTrue(result.isError(), () -> "应拒绝参数 " + arguments);
        }
        Mockito.verifyNoInteractions(timeRecordService);
    }

    @Test
    void testCallTimeRecordQueryByDateRange() {
        mcpClient.initialize();

        McpSchema.CallToolResult result =
                callTool("time_record_queryByDateRange", Map.of("startDate", "2026-05-01", "endDate", "2026-05-21"));

        assertNotNull(result);
        if (result.isError()) {
            System.err.println("Call tool error in time_record_queryByDateRange: " + result.content());
        }
        assertFalse(result.isError());
        McpSchema.TextContent content = (McpSchema.TextContent) result.content().get(0);
        assertTrue(content.text().contains("999"), "响应中应该包含 mock 数据 ID");
        assertTrue(content.text().contains("\"description\":\"完成开发与回归验证\""), "MCP 响应中应该包含时迹描述");
    }
}
