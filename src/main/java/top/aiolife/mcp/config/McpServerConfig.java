package top.aiolife.mcp.config;

import java.util.HashMap;
import java.util.Map;
import cn.dev33.satoken.stp.StpUtil;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.json.jackson3.JacksonMcpJsonMapper;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.spec.McpSchema;
import org.springframework.ai.mcp.server.webmvc.transport.WebMvcStreamableServerTransportProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.ServerResponse;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.json.JsonMapper;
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
    public WebMvcStreamableServerTransportProvider webMvcStreamableServerTransportProvider(McpJsonMapper mcpJsonMapper) {
        return WebMvcStreamableServerTransportProvider.builder()
                .mcpEndpoint("/mcp")
                .jsonMapper(mcpJsonMapper)
                .contextExtractor(serverRequest -> {
                    Map<String, Object> context = new HashMap<>();
                    Object loginId = StpUtil.getLoginIdDefaultNull();
                    context.put(LOGIN_ID_CONTEXT_KEY, loginId);
                    if (loginId != null && !StpUtil.isSwitch()) {
                        context.put(SESSION_HASH_CONTEXT_KEY, SecondaryLockSession.currentHash());
                    }
                    return McpTransportContext.create(context);
                })
                .build();
    }

    @Bean(destroyMethod = "close")
    public McpSyncServer mcpSyncServer(WebMvcStreamableServerTransportProvider transportProvider,
                                       McpJsonMapper mcpJsonMapper,
                                       McpToolHandlers mcpToolHandlers) {
        return McpServer.sync(transportProvider)
                .jsonMapper(mcpJsonMapper)
                .serverInfo("aio-life-server-mcp", "1.0.0")
                .capabilities(McpSchema.ServerCapabilities.builder()
                        .tools(true)
                        .build())
                .tools(mcpToolHandlers.getToolSpecifications())
                .build();
    }

    @Bean
    public RouterFunction<ServerResponse> mcpRouterFunction(WebMvcStreamableServerTransportProvider transportProvider,
                                                            McpSyncServer mcpSyncServer) {
        return transportProvider.getRouterFunction();
    }
}
