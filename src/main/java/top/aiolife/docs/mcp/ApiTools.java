package top.aiolife.docs.mcp;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import top.aiolife.mcp.annotation.McpDescription;
import top.aiolife.mcp.annotation.McpTool;
import top.aiolife.mcp.annotation.McpToolProvider;

/** 通用工具始终复用业务服务本次请求的身份，不接受目标地址、方法、请求头或用户身份。 */
@McpToolProvider
@RequiredArgsConstructor
@ConditionalOnProperty(name = "springdoc.api-docs.enabled", matchIfMissing = true)
public class ApiTools {
    private final ApiOperationRegistry registry;
    private final ApiDispatcher dispatcher;

    public record Search(
            @Size(max = 200) @McpDescription("业务关键词、标签或 operationId")
            String keyword,

            @McpDescription("模块 ID，可单独使用") String module,
            @Min(1) @McpDescription("页码，默认 1") Integer page,

            @Min(1) @Max(100) @McpDescription("每页摘要数，默认 10，最多 100")
            Integer pageSize) {
        public Search {
            if (keyword == null) {
                keyword = "";
            }
            if (module == null) {
                module = "";
            }
            if (page == null) {
                page = 1;
            }
            if (pageSize == null) {
                pageSize = 10;
            }
        }
    }

    public record Describe(
            @NotBlank @McpDescription("api_search 返回的 operationId")
            String operationId) {}

    public record Call(
            @NotBlank @McpDescription("api_search 返回的 operationId")
            String operationId,

            @McpDescription("路径变量对象，ID 用字符串") Map<String, Object> path,
            @McpDescription("平铺查询参数，重复键传数组") Map<String, Object> query,

            @McpDescription("仅 JSON 请求体，可为对象或数组。省略字段保留，清空按接口约定")
            Object body,

            @Valid @McpDescription("仅 upload=true 时提交，包含 name、contentType、base64")
            Upload file) {
        public Call {
            if (path == null) {
                path = Map.of();
            }
            if (query == null) {
                query = Map.of();
            }
        }
    }

    public record Upload(
            @NotBlank @McpDescription("不含路径的原文件名") String name,
            @NotBlank @McpDescription("文件 MIME 类型") String contentType,

            @NotBlank @McpDescription("文件内容的标准 Base64 编码，原文件最多 1 MiB")
            String base64) {}

    @McpTool(value = "搜索当前角色可通过 MCP 调用的 AIO Life 业务接口。无关键词和模块时列出模块，按 keyword 或 module 分页返回摘要。", readOnly = true)
    public Object api_search(Search input) {
        return registry.search(request(), input);
    }

    @McpTool(value = "读取一个 operationId 的完整输入与响应契约。执行前按返回的 tool、参数位置、约束和限制构造请求。", readOnly = true)
    public Object api_describe(Describe input) {
        var operation = registry.resolve(request(), input.operationId());
        var route = operation.route();
        var detail = operation.detail();
        var result = new LinkedHashMap<String, Object>();
        result.put("operationId", detail.operationId());
        result.put(
                "name",
                detail.definition()
                        .path("paths")
                        .path(detail.path())
                        .path(detail.method().toLowerCase(java.util.Locale.ROOT))
                        .path("summary")
                        .asString(""));
        result.put("method", detail.method());
        result.put("path", detail.path());
        result.put("tool", route.tool(detail.method()));
        if (route.upload()) {
            result.put("file", "上传单个文件，传 {name,contentType,base64}，最多 1 MiB");
        }
        if (route.binary()) {
            result.put("binary", "返回 contentType 和 base64，最多 1 MiB");
        }
        var definition = detail.definition();
        definition.remove("info");
        definition.remove("servers");
        result.put("definition", definition);
        return result;
    }

    @McpTool(value = "按 api_describe 的契约只读查询 AIO Life，提交 operationId 及所需 path、query。ID 为字符串。", readOnly = true)
    public Object api_query(Call input) throws Exception {
        return execute(input, "api_query");
    }

    @McpTool(value = "按契约执行用户明确授权的 AIO Life 写入或动作。删除、覆盖或批量操作前确认对象和影响范围，结果不明时不要重试。", destructive = true)
    public Object api_write(Call input) throws Exception {
        return execute(input, "api_write");
    }

    private Object execute(Call input, String tool) throws Exception {
        var request = request();
        var operation = registry.resolve(request, input.operationId());
        if (!tool.equals(operation.route().tool(operation.detail().method()))) {
            throw new IllegalArgumentException("操作类型不匹配，请按 api_describe 指定的工具执行");
        }
        return dispatcher.invoke(operation, request, input);
    }

    private HttpServletRequest request() {
        return ((ServletRequestAttributes) RequestContextHolder.currentRequestAttributes()).getRequest();
    }
}
