package top.aiolife.mcp.config;

import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.spec.McpSchema;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class McpJsonContractTest {

    private final McpJsonMapper mapper = new McpServerConfig().mcpJsonMapper();

    @Test
    void JSONRPC_保留数字请求ID和结果且不提前转换工具参数() throws IOException {
        var request = mapper.readValue("""
                {"jsonrpc":"2.0","id":9007199254740993,"method":"tools/call",
                 "params":{"name":"task_update","arguments":{"id":9007199254740995,"version":0}}}
                """, McpSchema.JSONRPCRequest.class);
        var call = mapper.convertValue(request.params(), McpSchema.CallToolRequest.class);
        assertEquals(9007199254740995L, call.arguments().get("id"));
        assertEquals(0, call.arguments().get("version"));

        var response = McpSchema.JSONRPCResponse.result(request.id(), 9007199254740997L);
        var decoded = mapper.readValue(mapper.writeValueAsBytes(response), McpSchema.JSONRPCResponse.class);
        assertEquals(9007199254740993L, decoded.id());
        assertEquals(9007199254740997L, decoded.result());
    }

    @Test
    void JSONRPC_区分报文读取失败与参数转换失败() {
        assertThrows(IOException.class, () -> mapper.readValue("{", McpSchema.JSONRPCRequest.class));
        assertThrows(IllegalArgumentException.class, () -> mapper.convertValue(List.of(1, 2), Long.class));
    }
}
