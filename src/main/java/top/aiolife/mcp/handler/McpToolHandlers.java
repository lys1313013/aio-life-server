package top.aiolife.mcp.handler;

import cn.dev33.satoken.stp.StpUtil;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import top.aiolife.mcp.config.McpServerConfig;
import top.aiolife.mcp.invoker.McpToolInvoker;
import top.aiolife.mcp.registry.McpToolRegistry;

/**
 * MCP 工具处理器
 *
 * @author Lys
 * @date 2026/04/25
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class McpToolHandlers {

    private final McpToolRegistry toolRegistry;
    private final McpToolInvoker toolInvoker;

    public List<McpServerFeatures.SyncToolSpecification> getToolSpecifications() {
        return toolRegistry.getAllTools().stream()
                .map(tool -> McpServerFeatures.SyncToolSpecification.builder()
                        .tool(tool.mcpTool())
                        .callHandler(
                                (exchange, request) -> invoke(tool, request.arguments(), exchange.transportContext()))
                        .build())
                .toList();
    }

    public McpSchema.CallToolResult invoke(
            McpToolRegistry.RegisteredMcpTool tool, Map<String, Object> arguments, McpTransportContext context) {
        Object loginId = currentLoginId(context);
        String sessionHash = (String) context.get(McpServerConfig.SESSION_HASH_CONTEXT_KEY);
        RequestAttributes requestAttributes = RequestContextHolder.getRequestAttributes();
        if (requestAttributes == null
                && context.get(McpServerConfig.REQUEST_CONTEXT_KEY) instanceof RequestAttributes source) {
            requestAttributes = source;
        }
        log.info("[MCP] 用户 {} 调用工具 {}", loginId == null ? "unknown" : loginId, tool.name());
        return toolInvoker.invoke(tool, arguments, loginId, sessionHash, requestAttributes);
    }

    private Object currentLoginId(McpTransportContext context) {
        Object transportLoginId = context.get(McpServerConfig.LOGIN_ID_CONTEXT_KEY);
        if (transportLoginId != null) {
            return transportLoginId;
        }
        try {
            return StpUtil.getLoginIdDefaultNull();
        } catch (Exception exception) {
            return null;
        }
    }
}
