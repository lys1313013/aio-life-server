package top.aiolife.mcp.config;

import cn.dev33.satoken.stp.StpUtil;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.json.jackson3.JacksonMcpJsonMapper;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpServerFeatures.SyncResourceSpecification;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.spec.McpSchema;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.ai.mcp.server.webmvc.transport.WebMvcModernServerTransport;
import org.springframework.ai.mcp.server.webmvc.transport.WebMvcStreamableServerTransportProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.context.request.async.WebAsyncUtils;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.ServerRequest;
import org.springframework.web.servlet.function.ServerResponse;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.docs.service.ApiSkill;
import top.aiolife.mcp.handler.McpToolHandlers;
import top.aiolife.sso.util.SecondaryLockSession;

/**
 * MCP Server 配置
 *
 * @author Lys
 * @date 2026/04/25
 */
@Configuration
public class McpServerConfig {

    static final String ENDPOINT = "/mcp";
    static final String SERVER_NAME = "aio-life-server-mcp";
    static final String SERVER_VERSION = "1.0.0";
    static final String INSTRUCTIONS = "处理 AIO Life 生活数据时按需加载 aio-life-api 技能。"
            + "若客户端不支持技能，可读取 MCP 资源 " + ApiSkill.URI
            + " 或调用无参数工具 aio_life_skill 获取同一份指南。已读取时无需重复加载。"
            + "专用工具未覆盖时，如有 api_search，用它搜索操作，再用 api_describe 读取单个契约，"
            + "按返回的 tool 选择 api_query 或 api_write。遇到权限或二级锁限制时停止。";

    public static final String REQUEST_CONTEXT_KEY = "mcpRequest";
    public static final String LOGIN_ID_CONTEXT_KEY = "loginId";
    public static final String SESSION_HASH_CONTEXT_KEY = "secondaryLockSessionHash";

    /**
     * JSON-RPC 信封和参数保留数字类型，工具调用前才能识别并拒绝数字业务 ID。
     * 工具结果由 McpToolInvoker 使用业务 ObjectMapper 序列化。
     */
    @Bean
    public McpJsonMapper mcpJsonMapper() {
        return new JacksonMcpJsonMapper(JsonMapper.builderWithJackson2Defaults()
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS, DateTimeFeature.WRITE_DURATIONS_AS_TIMESTAMPS)
                .build());
    }

    @Bean
    public WebMvcStreamableServerTransportProvider webMvcStreamableServerTransportProvider(
            McpJsonMapper mcpJsonMapper) {
        return WebMvcStreamableServerTransportProvider.builder()
                .mcpEndpoint(ENDPOINT)
                .jsonMapper(mcpJsonMapper)
                .contextExtractor(McpServerConfig::currentContext)
                .build();
    }

    static McpTransportContext currentContext(ServerRequest request) {
        Map<String, Object> context = new HashMap<>();
        // 旧传输会切换工作线程。只在本次调用中保存 MVC 请求，不存入 MCP 会话。
        context.put(REQUEST_CONTEXT_KEY, new ServletRequestAttributes(request.servletRequest()));
        Object loginId = StpUtil.getLoginIdDefaultNull();
        context.put(LOGIN_ID_CONTEXT_KEY, loginId);
        if (loginId != null && !StpUtil.isSwitch()) {
            context.put(SESSION_HASH_CONTEXT_KEY, SecondaryLockSession.currentHash());
        }
        return McpTransportContext.create(context);
    }

    @Bean(destroyMethod = "close")
    public McpSyncServer mcpSyncServer(
            WebMvcStreamableServerTransportProvider transportProvider,
            McpJsonMapper mcpJsonMapper,
            McpToolHandlers mcpToolHandlers,
            ApiSkill skill) {
        var resource = McpSchema.Resource.builder(ApiSkill.URI, ApiSkill.NAME)
                .description(skill.description())
                .mimeType(ApiSkill.MIME_TYPE)
                .size(skill.size())
                .build();
        var contents = McpSchema.TextResourceContents.builder(ApiSkill.URI, skill.text())
                .mimeType(ApiSkill.MIME_TYPE)
                .build();
        return McpServer.sync(transportProvider)
                .jsonMapper(mcpJsonMapper)
                .serverInfo(SERVER_NAME, SERVER_VERSION)
                .instructions(INSTRUCTIONS)
                .capabilities(McpSchema.ServerCapabilities.builder()
                        .tools(true)
                        .resources(false, false)
                        .build())
                .resources(new SyncResourceSpecification(
                        resource,
                        (exchange, request) -> McpSchema.ReadResourceResult.builder(List.of(contents))
                                .build()))
                .tools(mcpToolHandlers.getToolSpecifications())
                .build();
    }

    /** 同一端点只选择一次传输层，避免两个路由争用请求体或把新版写入重试到旧会话。 */
    @Bean
    public RouterFunction<ServerResponse> mcpRouterFunction(
            WebMvcStreamableServerTransportProvider transportProvider,
            McpSyncServer mcpSyncServer,
            WebMvcModernServerTransport modernTransport,
            McpSseListeners listeners) {
        RouterFunction<ServerResponse> legacy = transportProvider
                .getRouterFunction()
                .filter((request, next) -> {
                    // POST 的工具结果也可能经 SSE 返回，只跟踪独立的 GET 监听。
                    if (HttpMethod.GET.equals(request.method())) {
                        WebAsyncUtils.getAsyncManager(request.servletRequest())
                                .registerDeferredResultInterceptor(listeners, listeners);
                    }
                    return next.handle(request);
                });
        var modern = modernTransport.getRouterFunction();
        return request -> {
            String version = request.headers().firstHeader("MCP-Protocol-Version");
            boolean modernRequest = request.headers().firstHeader("Mcp-Method") != null
                    || (version != null && version.compareTo("2026-07-28") >= 0);
            return (modernRequest ? modern : legacy).route(request);
        };
    }
}
