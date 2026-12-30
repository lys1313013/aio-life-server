package top.aiolife.mcp.invoker;

import io.modelcontextprotocol.spec.McpSchema;
import jakarta.validation.Validator;
import java.lang.reflect.InvocationTargetException;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.core.constant.ResponseCodeConst;
import top.aiolife.core.exception.SecondaryLockRequiredException;
import top.aiolife.mcp.auth.McpSaTokenScope;
import top.aiolife.mcp.registry.McpToolRegistry;
import top.aiolife.sso.service.SecondaryLockGuard;

/**
 * MCP 工具调用器
 *
 * @author Lys
 */
@Component
@RequiredArgsConstructor
public class McpToolInvoker {

    private static final JsonMapper TOOL_INPUT = JsonMapper.builder().build();
    private final ObjectMapper objectMapper;
    private final Validator validator;
    private final SecondaryLockGuard secondaryLockGuard;

    public McpSchema.CallToolResult invoke(
            McpToolRegistry.RegisteredMcpTool tool,
            Map<String, Object> arguments,
            Object loginId,
            String sessionHash,
            RequestAttributes requestAttributes) {
        try {
            Object result = McpSaTokenScope.runWithContext(loginId, sessionHash, requestAttributes, () -> {
                secondaryLockGuard.checkTool(tool.name());
                return invokeTool(tool, arguments);
            });
            return McpSchema.CallToolResult.builder()
                    .addTextContent(toJson(result))
                    .isError(false)
                    .build();
        } catch (InvocationTargetException exception) {
            Throwable targetException = exception.getTargetException();
            return failure(tool, targetException == null ? exception : targetException);
        } catch (Exception exception) {
            return failure(tool, exception);
        }
    }

    private Object invokeTool(McpToolRegistry.RegisteredMcpTool tool, Map<String, Object> arguments)
            throws IllegalAccessException, InvocationTargetException {
        tool.method().setAccessible(true);
        if (tool.method().getParameterCount() == 0) {
            return tool.method().invoke(tool.bean());
        }
        if (arguments != null) {
            Map<?, ?> properties = (Map<?, ?>) tool.mcpTool().inputSchema().get("properties");
            if (!properties.keySet().containsAll(arguments.keySet())) {
                throw new IllegalArgumentException("包含未知工具参数，请重新读取 inputSchema");
            }
            for (var entry : arguments.entrySet()) {
                Object definition = properties.get(entry.getKey());
                if (definition instanceof Map<?, ?> schema
                        && "string".equals(schema.get("type"))
                        && entry.getValue() != null
                        && !(entry.getValue() instanceof String)) {
                    throw new IllegalArgumentException(entry.getKey() + " 必须使用字符串，不接受数字自动转换");
                }
            }
        }
        // 通用调用的嵌套参数需保持原始 JSON 类型，尤其不能先把数值 ID 序列化成字符串。
        var inputMapper = tool.name().startsWith("api_") ? TOOL_INPUT : objectMapper;
        Object input;
        try {
            input = inputMapper.convertValue(arguments == null ? Map.of() : arguments, tool.inputType());
        } catch (IllegalArgumentException ex) {
            if (inputMapper != TOOL_INPUT) {
                throw ex;
            }
            throw new IllegalArgumentException("工具参数类型不匹配，请核对 inputSchema");
        }
        var violations = validator.validate(input);
        if (!violations.isEmpty()) {
            throw new IllegalArgumentException(violations.stream()
                    .map(value -> value.getPropertyPath() + ": " + value.getMessage())
                    .sorted()
                    .collect(java.util.stream.Collectors.joining("; ")));
        }
        return tool.method().invoke(tool.bean(), input);
    }

    private String toJson(Object result) {
        if (result instanceof String value) {
            return value;
        }
        return objectMapper.writeValueAsString(result);
    }

    private McpSchema.CallToolResult failure(McpToolRegistry.RegisteredMcpTool tool, Throwable error) {
        if (error instanceof SecondaryLockRequiredException locked) {
            return errorResult(toJson(Map.of(
                    "code",
                    ResponseCodeConst.SECONDARY_LOCK_REQUIRED,
                    "message",
                    locked.getMessage(),
                    "data",
                    Map.of("menuPath", locked.getMenuPath()))));
        }
        if (tool.name().startsWith("api_")) {
            if (error instanceof org.springframework.web.server.ResponseStatusException status) {
                return errorResult(status.getReason());
            }
            if (!(error instanceof IllegalArgumentException)) {
                return errorResult("通用工具执行失败，请核对操作。写入结果不明时请先查询，勿重复提交");
            }
        }
        return errorResult(error.getMessage());
    }

    private McpSchema.CallToolResult errorResult(String errorMessage) {
        String safeMessage = errorMessage == null ? "工具执行失败" : errorMessage;
        return McpSchema.CallToolResult.builder()
                .addTextContent(safeMessage)
                .isError(true)
                .build();
    }
}
