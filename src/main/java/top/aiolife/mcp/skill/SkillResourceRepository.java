package top.aiolife.mcp.skill;

import io.modelcontextprotocol.modern.McpException;
import io.modelcontextprotocol.modern.McpSchema;
import io.modelcontextprotocol.modern.server.McpRequestContext;
import io.modelcontextprotocol.modern.server.McpSyncResponse;
import io.modelcontextprotocol.modern.server.feature.McpSyncResource;
import io.modelcontextprotocol.modern.server.feature.McpSyncResourceRepository;
import io.modelcontextprotocol.modern.server.feature.ResourcesPage;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import top.aiolife.docs.service.ApiSkill;

/** 只读取内置技能，不把客户端传入的 URI 当成文件路径或下载地址。 */
@Component
@RequiredArgsConstructor
public final class SkillResourceRepository implements McpSyncResourceRepository {
    private final ApiSkill skill;

    @Override
    public ResourcesPage list(McpRequestContext ctx, String cursor) {
        if (cursor != null) {
            throw McpException.invalidParams("无效的资源分页游标");
        }
        var resource = McpSchema.Resource.builder(ApiSkill.URI, ApiSkill.NAME)
                .description(skill.description())
                .mimeType(ApiSkill.MIME_TYPE)
                .size(skill.size())
                .build();
        return ResourcesPage.of(List.of(resource));
    }

    @Override
    public McpSyncResource find(McpRequestContext ctx, String uri) {
        if (!ApiSkill.URI.equals(uri)) {
            return null;
        }
        return McpSyncResource.of((context, request) -> {
            var file = McpSchema.TextResourceContents.builder(ApiSkill.URI, skill.text())
                    .mimeType(ApiSkill.MIME_TYPE)
                    .build();
            return McpSyncResponse.result(McpSchema.ReadResourceResult.builder(List.of(file))
                    .ttlMs(SkillsFeature.TTL_MS)
                    .cacheScope(McpSchema.CacheScope.PRIVATE)
                    .build());
        });
    }
}
