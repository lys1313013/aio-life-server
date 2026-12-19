package top.aiolife.record.mcp;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.context.second.SaTokenSecondContext;
import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.dao.SaTokenDaoDefaultImpl;
import cn.dev33.satoken.dao.SaTokenDaoRedisJackson;
import cn.dev33.satoken.spring.SaTokenContextForSpringInJakartaServlet;
import cn.dev33.satoken.stp.StpLogic;
import cn.dev33.satoken.stp.StpUtil;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.mockito.ArgumentCaptor;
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
import org.springframework.context.annotation.Primary;
import top.aiolife.config.SaTokenConfig;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.mcp.auth.McpSaTokenScope;
import top.aiolife.record.api.*;
import top.aiolife.record.mapper.IBVideoMapper;
import top.aiolife.record.mcp.req.TimeRecordDateRangeMcpReq;
import top.aiolife.record.pojo.entity.TimeRecordEntity;
import top.aiolife.record.pojo.req.TimeRecordReq;
import top.aiolife.record.pojo.req.TimeRecordSaveReq;
import top.aiolife.record.pojo.req.TaskStateReq;
import top.aiolife.record.pojo.vo.TaskVO;
import top.aiolife.config.JsonConfig;
import org.springframework.context.annotation.Import;
import top.aiolife.record.pojo.vo.TimeRecordDateRangeVO;
import top.aiolife.record.service.IAnniversaryRecordService;
import top.aiolife.record.service.IGoalService;
import top.aiolife.record.service.IMovieService;
import top.aiolife.record.service.IReadRecordService;
import top.aiolife.record.service.ITaskService;
import top.aiolife.record.service.ITimeRecordService;
import top.aiolife.record.service.ITimeTrackerCategoryService;
import top.aiolife.record.service.ThoughtCreationService;
import top.aiolife.sso.interceptor.ApiKeyInterceptor;
import top.aiolife.sso.interceptor.SecondaryLockInterceptor;
import top.aiolife.sso.interceptor.UserLastActiveInterceptor;
import top.aiolife.sso.service.AccountStatusGuard;
import top.aiolife.sso.service.SecondaryLockGuard;
import top.aiolife.sso.util.SecondaryLockSession;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, classes = RecordMcpE2ETest.MinimalTestApp.class, properties = {
        "spring.main.allow-bean-definition-overriding=true",
        "sa-token.is-read-redis=false",
        "sa-token.is-write-redis=false",
        "server.servlet.context-path=/"
})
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
    private SaTokenSecondContext originalSaTokenSecondContext;

    @Configuration
    @EnableAutoConfiguration(exclude = {
            DataSourceAutoConfiguration.class,
            DataSourceTransactionManagerAutoConfiguration.class,
            SaTokenDaoRedisJackson.class
    })
    @ComponentScan(basePackages = {
            "top.aiolife.mcp",
            "top.aiolife.record.mcp"
    }, excludeFilters = {
            @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = {
                    McpSaTokenScope.class
            }),
            @ComponentScan.Filter(type = FilterType.REGEX, pattern = "top\\.aiolife\\.sso\\..*")
    })
    @Import(JsonConfig.class)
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
            Mockito.when(service.findLatestEndMinute(Mockito.anyLong(), Mockito.any())).thenReturn(60);
            Mockito.when(service.saveTimeRecord(Mockito.anyLong(), Mockito.any()))
                    .thenReturn("2099999999999999999");
            return service;
        }

        @Bean @Primary public ThoughtCreationService thoughtCreationService() {
            return Mockito.mock(ThoughtCreationService.class);
        }

        @Bean @Primary public ITimeTrackerCategoryService timeTrackerCategoryService() {
            return Mockito.mock(ITimeTrackerCategoryService.class);
        }

        @Bean @Primary public MovieController movieController() { return new MovieController(null, null); }
        @Bean @Primary public ReadRecordController readRecordController() { return new ReadRecordController(null); }
        @Bean @Primary public ITaskService taskService() {
            return Mockito.mock(ITaskService.class);
        }

        @Bean @Primary public IMovieService movieService() {
            return (IMovieService) Proxy.newProxyInstance(
                IMovieService.class.getClassLoader(), new Class[]{IMovieService.class}, (p, m, a) -> null);
        }

        @Bean @Primary public IReadRecordService readRecordService() {
            return (IReadRecordService) Proxy.newProxyInstance(
                IReadRecordService.class.getClassLoader(), new Class[]{IReadRecordService.class}, (p, m, a) -> null);
        }

        @Bean @Primary public IAnniversaryRecordService anniversaryRecordService() {
            return (IAnniversaryRecordService) Proxy.newProxyInstance(
                IAnniversaryRecordService.class.getClassLoader(),
                new Class[]{IAnniversaryRecordService.class}, (p, m, a) -> null);
        }

        @Bean @Primary public IGoalService goalService() {
            return (IGoalService) Proxy.newProxyInstance(
                IGoalService.class.getClassLoader(),
                new Class[]{IGoalService.class}, (p, m, a) -> null);
        }

        @Bean @Primary public IBVideoMapper bVideoMapper() {
            return (IBVideoMapper) Proxy.newProxyInstance(
                IBVideoMapper.class.getClassLoader(),
                new Class[]{IBVideoMapper.class}, (p, m, a) -> null);
        }
    }

    @BeforeEach
    void setUp() {
        Mockito.reset(taskService, secondaryLockGuard);
        originalStpLogic = StpUtil.getStpLogic();
        // Spring 可能复用测试上下文，但 SaManager 的全局状态会被其他测试替换。
        originalSaTokenContext = SaManager.getSaTokenContext();
        originalSaTokenSecondContext = SaManager.getSaTokenSecondContext();
        SaManager.setSaTokenContext(new SaTokenContextForSpringInJakartaServlet());
        // MCP 工具在工作线程执行，复用生产环境的线程本地上下文。
        new SaTokenConfig(Mockito.mock(ApiKeyInterceptor.class), Mockito.mock(SecondaryLockInterceptor.class),
                Mockito.mock(UserLastActiveInterceptor.class), Mockito.mock(AccountStatusGuard.class)).initSecondContext();
        StpLogic mockLogic = new StpLogic("login") {
            @Override
            public long getLoginIdAsLong() {
                return 1L;
            }
            @Override
            public Object getLoginIdDefaultNull() {
                return 1L;
            }
            @Override
            public String getTokenValue() {
                return isSwitch() ? null : "mcp-login-session";
            }
            @Override
            public void checkLogin() {
                // 不做任何检查
            }
        };
        StpUtil.setStpLogic(mockLogic);

        String url = "http://localhost:" + port + "/mcp";
        HttpClientStreamableHttpTransport transport = HttpClientStreamableHttpTransport.builder(url).build();
        mcpClient = McpClient.sync(transport).requestTimeout(Duration.ofSeconds(10)).build();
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
            SaManager.setSaTokenSecondContext(originalSaTokenSecondContext);
        }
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
                .findFirst().orElseThrow();
        Map<?, ?> idSchema = (Map<?, ?>) ((Map<?, ?>) updateTool.inputSchema().get("properties")).get("id");
        assertEquals("string", idSchema.get("type"), "任务ID必须使用字符串传输");
    }

    @Test
    void toolSchemaAndValidationRejectMissingContentAndInvalidPriority() {
        mcpClient.initialize();
        var tools = mcpClient.listTools().tools();
        for (String name : List.of("goal_progress_update", "task_save", "task_update")) {
            var tool = tools.stream().filter(value -> value.name().equals(name)).findFirst().orElseThrow();
            String id = name.equals("goal_progress_update") ? "goalId" : name.equals("task_save") ? "projectId" : "id";
            var required = (List<?>) tool.inputSchema().get("required");
            assertEquals(!name.equals("task_save"), required.contains(id));
            if (name.equals("task_save")) assertTrue(required.contains("title"));
            if (name.equals("task_update")) assertTrue(required.contains("version"));
            Map<?, ?> schema = (Map<?, ?>) ((Map<?, ?>) tool.inputSchema().get("properties")).get(id);
            assertEquals("string", schema.get("type"));
            assertEquals("^[1-9][0-9]*$", schema.get("pattern"));
        }
        var thought = mcpClient.callTool(new McpSchema.CallToolRequest("thought_save", Map.of()));
        assertTrue(thought.isError());
        assertTrue(((McpSchema.TextContent) thought.content().getFirst()).text().contains("content"));
        var priority = mcpClient.callTool(new McpSchema.CallToolRequest("task_save",
                Map.of("projectId", "9007199254740993", "title", "模拟待办", "priority", 3)));
        assertTrue(priority.isError());
        assertTrue(((McpSchema.TextContent) priority.content().getFirst()).text().contains("priority"));
        var numericId = mcpClient.callTool(new McpSchema.CallToolRequest("task_update",
                Map.of("id", 9007199254740993L, "version", 0, "status", 2)));
        assertTrue(numericId.isError());
        for (var args : List.of(Map.<String, Object>of("id", "1", "version", 0),
                Map.<String, Object>of("id", "1", "priority", 0),
                Map.<String, Object>of("id", "1", "version", 0, "status", 3),
                Map.<String, Object>of("id", "1", "version", 0, "isStarred", 2))) {
            assertTrue(mcpClient.callTool(new McpSchema.CallToolRequest("task_update", args)).isError());
        }
        Mockito.verifyNoInteractions(taskService);
    }

    @Test
    void testTaskUpdate_协议调用保留大整数和零值() {
        TaskVO task = new TaskVO();
        task.setId(2112457917496135682L);
        task.setVersion(1);
        Mockito.when(taskService.state(Mockito.eq(1L), Mockito.eq(task.getId()), Mockito.any())).thenReturn(task);
        mcpClient.initialize();
        var result = mcpClient.callTool(new McpSchema.CallToolRequest("task_update",
                Map.of("id", "2112457917496135682", "version", 0, "isStarred", 0, "status", 0)));

        assertFalse(result.isError());
        String content = ((McpSchema.TextContent) result.content().getFirst()).text();
        assertTrue(content.contains("\"2112457917496135682\""), content);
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
        var result = mcpClient.callTool(new McpSchema.CallToolRequest(
                "task_update", Map.of("id", "2112457917496135682", "version", 0, "isStarred", 1)));

        assertTrue(result.isError());
        assertTrue(((McpSchema.TextContent) result.content().getFirst()).text().contains("无权限"));
    }

    @Test
    void testCallTimeRecordSaveTool() {
        Mockito.doAnswer(call -> {
            assertEquals(SecondaryLockSession.hash("mcp-login-session"), SecondaryLockSession.currentHash());
            return null;
        }).when(secondaryLockGuard).checkTool("time_record_save");
        mcpClient.initialize();

        McpSchema.CallToolResult result = mcpClient.callTool(new McpSchema.CallToolRequest(
                "time_record_save",
                Map.of("date", "2026-05-21", "title", "Test", "startMinute", 600, "endMinute", 659)
        ));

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
                .filter(value -> value.name().equals("time_record_update")).findFirst().orElseThrow();
        assertEquals(List.of("id"), tool.inputSchema().get("required"));
        Map<?, ?> properties = assertInstanceOf(Map.class, tool.inputSchema().get("properties"));
        Map<?, ?> idSchema = assertInstanceOf(Map.class, properties.get("id"));
        assertEquals("string", idSchema.get("type"));

        var result = mcpClient.callTool(new McpSchema.CallToolRequest(tool.name(),
                Map.of("id", "9007199254740993", "date", "2026-11-21", "startMinute", 0, "description", "")));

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
        for (Map<String, Object> arguments : List.<Map<String, Object>>of(
                Map.of("title", "通勤"), Map.of("id", 9007199254740993L, "title", "通勤"),
                Map.of("id", id), Map.of("id", id, "startMinute", -1), Map.of("id", id, "endMinute", 1440),
                Map.of("id", id, "startMinute", 0.5), Map.of("id", id, "endMinute", "599"),
                Map.of("id", id, "categoryId", "9223372036854775808"), Map.of("id", id, "date", "2026-02-30"),
                Map.of("id", id, "exercises", List.of()))) {
            var result = mcpClient.callTool(new McpSchema.CallToolRequest("time_record_update", arguments));
            assertTrue(result.isError(), () -> "应拒绝参数 " + arguments);
        }
        Mockito.verifyNoInteractions(timeRecordService);
    }

    @Test
    void testCallTimeRecordQueryByDateRange() {
        mcpClient.initialize();

        McpSchema.CallToolResult result = mcpClient.callTool(new McpSchema.CallToolRequest(
                "time_record_queryByDateRange",
                Map.of("startDate", "2026-05-01", "endDate", "2026-05-21")
        ));

        assertNotNull(result);
        if (result.isError()) {
            System.err.println("Call tool error in time_record_queryByDateRange: " + result.content());
        }
        assertFalse(result.isError());
        McpSchema.TextContent content = (McpSchema.TextContent) result.content().get(0);
        assertTrue(content.text().contains("999"), "响应中应该包含 mock 数据 ID");
        assertTrue(content.text().contains("\"description\":\"完成开发与回归验证\""),
                "MCP 响应中应该包含时迹描述");
    }
}
