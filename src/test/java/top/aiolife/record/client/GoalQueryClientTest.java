package top.aiolife.record.client;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.record.config.GoalProgressProperties;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GoalQueryClientTest {
    @Test
    void 查询失败返回公开提示而不回传上游内部细节() throws Exception {
        for (String path : new String[] {"/finance/income", "https://other.invalid/"}) {
            var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/graphql", exchange -> {
                byte[] body = ("{\"errors\":[{\"extensions\":{\"code\":\"ACCESS_DENIED\",\"fixtureDetail\":\"" + path
                                + "\"}}]}")
                        .getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(403, body.length);
                try (var out = exchange.getResponseBody()) {
                    out.write(body);
                }
            });
            server.start();
            try {
                var properties = new GoalProgressProperties();
                properties.setQueryUrl(
                        URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/graphql"));
                var json = JsonMapper.builderWithJackson2Defaults().build();
                var client = new GoalQueryClient(properties, json);
                var error = assertThrows(
                        IllegalArgumentException.class,
                        () -> client.execute("{progress}", json.createObjectNode(), "fixture-session"));
                assertFalse(error.getMessage().contains(path));
            } finally {
                server.stop(0);
            }
        }
    }
}
