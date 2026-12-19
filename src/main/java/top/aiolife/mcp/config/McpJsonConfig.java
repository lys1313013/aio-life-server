package top.aiolife.mcp.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.json.McpJsonMapperSupplier;
import io.modelcontextprotocol.json.TypeRef;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * JSON-RPC 信封保留参数原始类型，避免数字 ID 在工具校验前就被 Long 序列化器转为字符串。
 * 工具结果仍由 McpToolInvoker 使用业务 ObjectMapper 输出。
 */
@Component
public class McpJsonConfig implements McpJsonMapperSupplier {

    private final ObjectMapper objectMapper;

    public McpJsonConfig(Jackson2ObjectMapperBuilder builder) {
        this.objectMapper = builder.createXmlMapper(false).build();
    }

    @Override
    public McpJsonMapper get() {
        return new McpJsonMapper() {
            @Override
            public <T> T readValue(String content, Class<T> type) throws IOException {
                return objectMapper.readValue(content, type);
            }

            @Override
            public <T> T readValue(byte[] content, Class<T> type) throws IOException {
                return objectMapper.readValue(content, type);
            }

            @Override
            public <T> T readValue(String content, TypeRef<T> type) throws IOException {
                return objectMapper.readValue(content, objectMapper.getTypeFactory().constructType(type.getType()));
            }

            @Override
            public <T> T readValue(byte[] content, TypeRef<T> type) throws IOException {
                return objectMapper.readValue(content, objectMapper.getTypeFactory().constructType(type.getType()));
            }

            @Override
            public <T> T convertValue(Object fromValue, Class<T> type) {
                return objectMapper.convertValue(fromValue, type);
            }

            @Override
            public <T> T convertValue(Object fromValue, TypeRef<T> type) {
                return objectMapper.convertValue(fromValue, objectMapper.getTypeFactory().constructType(type.getType()));
            }

            @Override
            public String writeValueAsString(Object value) throws IOException {
                return objectMapper.writeValueAsString(value);
            }

            @Override
            public byte[] writeValueAsBytes(Object value) throws IOException {
                return objectMapper.writeValueAsBytes(value);
            }
        };
    }
}
