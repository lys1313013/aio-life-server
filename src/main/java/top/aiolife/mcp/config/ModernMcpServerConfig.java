package top.aiolife.mcp.config;

import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.modern.McpSchema;
import io.modelcontextprotocol.modern.server.McpServer;
import io.modelcontextprotocol.modern.server.feature.ResourcesFeature;
import io.modelcontextprotocol.modern.server.feature.ToolsFeature;
import org.springframework.ai.mcp.server.webmvc.transport.WebMvcModernServerTransport;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import top.aiolife.mcp.adapter.ModernMcpToolAdapter;
import top.aiolife.mcp.skill.SkillResourceRepository;
import top.aiolife.mcp.skill.SkillsFeature;

/** 2026-07-28 无状态请求与旧会话共用 MCP 认证上下文及工具。 */
@Configuration(proxyBeanMethods = false)
public class ModernMcpServerConfig {
    @Bean(destroyMethod = "closeGracefully")
    public McpServer modernMcpServer(
            McpJsonMapper mapper, ModernMcpToolAdapter tools, SkillResourceRepository resources, SkillsFeature skills) {
        return McpServer.builder()
                .serverInfo(
                        McpSchema.Implementation.builder(McpServerConfig.SERVER_NAME, McpServerConfig.SERVER_VERSION)
                                .build())
                .instructions(McpServerConfig.INSTRUCTIONS)
                .jsonMapper(mapper)
                .feature(ToolsFeature.ofSync(tools))
                .feature(ResourcesFeature.ofSync(resources))
                .feature(skills)
                .build();
    }

    @Bean
    public WebMvcModernServerTransport modernTransport(McpServer modernMcpServer, McpJsonMapper mapper) {
        return WebMvcModernServerTransport.builder(modernMcpServer)
                .messageEndpoint(McpServerConfig.ENDPOINT)
                .jsonMapper(mapper)
                .contextExtractor(McpServerConfig::currentContext)
                .build();
    }
}
