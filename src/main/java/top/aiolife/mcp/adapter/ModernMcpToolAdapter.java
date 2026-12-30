package top.aiolife.mcp.adapter;

import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.modern.McpException;
import io.modelcontextprotocol.modern.McpSchema;
import io.modelcontextprotocol.modern.server.McpRequestContext;
import io.modelcontextprotocol.modern.server.McpSyncResponse;
import io.modelcontextprotocol.modern.server.feature.McpSyncTool;
import io.modelcontextprotocol.modern.server.feature.McpSyncToolRepository;
import io.modelcontextprotocol.modern.server.feature.ToolsPage;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;
import top.aiolife.mcp.handler.McpToolHandlers;
import top.aiolife.mcp.registry.McpToolRegistry;

/** 复用工具注册表和调用入口，仅在 SDK 的两套协议类型之间转换。 */
@Component
public final class ModernMcpToolAdapter implements McpSyncToolRepository {
    private final Map<String, McpSyncTool> tools = new LinkedHashMap<>();

    public ModernMcpToolAdapter(McpToolRegistry registry, McpToolHandlers handlers, McpJsonMapper mapper) {
        for (var tool : registry.getAllTools()) {
            var definition = mapper.convertValue(tool.mcpTool(), McpSchema.Tool.class);
            tools.put(tool.name(), McpSyncTool.of(definition, (ctx, request) -> {
                var result = handlers.invoke(tool, request.arguments(), ctx.transportContext());
                return McpSyncResponse.result(mapper.convertValue(result, McpSchema.CallToolResult.class));
            }));
        }
    }

    @Override
    public ToolsPage list(McpRequestContext ctx, String cursor) {
        if (cursor != null) {
            throw McpException.invalidParams("无效的工具分页游标");
        }
        return ToolsPage.of(tools.values().stream().map(McpSyncTool::definition).toList());
    }

    @Override
    public McpSyncTool find(McpRequestContext ctx, String name) {
        return tools.get(name);
    }
}
