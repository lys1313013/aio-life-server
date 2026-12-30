package top.aiolife.mcp.skill;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.modelcontextprotocol.modern.McpException;
import io.modelcontextprotocol.modern.McpSchema;
import io.modelcontextprotocol.modern.server.McpAsyncResponse;
import io.modelcontextprotocol.modern.server.McpFeature;
import io.modelcontextprotocol.modern.server.McpRequestContext;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import top.aiolife.docs.service.ApiSkill;

/** MCP 2026-07-28 Skills 扩展。发现只返回清单，文件内容由 resources/read 按需提供。 */
@Component
public final class SkillsFeature implements McpFeature {
    static final long TTL_MS = 300_000L;
    private final Entry entry;

    public SkillsFeature(ApiSkill skill) {
        var file = new FileEntry(ApiSkill.URI, skill.digest(), skill.size());
        entry = new Entry(ApiSkill.URI, skill.frontmatter(), List.of(file));
    }

    @Override
    public void capabilities(McpSchema.ServerCapabilities.Builder builder) {
        builder.extension("io.modelcontextprotocol/skills", Map.of());
    }

    @Override
    public Set<String> methods() {
        return Set.of("skills/list", "skills/get");
    }

    @Override
    public Mono<McpAsyncResponse<SkillResult>> handle(McpRequestContext ctx, Object params) {
        if (!(params instanceof Map<?, ?> arguments)) {
            return Mono.error(McpException.invalidParams("技能参数必须为对象"));
        }
        if ("skills/list".equals(ctx.method())) {
            if (arguments.get("cursor") != null) {
                return Mono.error(McpException.invalidParams("无效的技能分页游标"));
            }
            return Mono.just(McpAsyncResponse.result(new SkillResult(List.of(entry), null)));
        }
        if (!entry.uri().equals(arguments.get("uri"))) {
            return Mono.error(McpException.invalidParams("未知技能 URI"));
        }
        return Mono.just(McpAsyncResponse.result(new SkillResult(null, entry)));
    }

    private record FileEntry(String uri, String digest, long size) {}

    private record Entry(String uri, Map<String, Object> frontmatter, List<FileEntry> resources) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record SkillResult(
            List<Entry> skills,
            Entry skill,
            String resultType,
            Long ttlMs,
            McpSchema.CacheScope cacheScope,
            @JsonProperty("_meta") Map<String, Object> meta)
            implements McpSchema.CacheableResult {
        SkillResult(List<Entry> skills, Entry skill) {
            this(skills, skill, McpSchema.ResultType.COMPLETE, TTL_MS, McpSchema.CacheScope.PRIVATE, null);
        }
    }
}
