package top.aiolife.record.config;

import java.net.HttpURLConnection;
import java.net.URI;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ThirdPartyRestClientConfigTest {
    @Test
    void 力扣和MBTI共享的连接和读取超时均生效() throws Exception {
        var builder = ThirdPartyRestClientConfig.builder();
        var factory = (SimpleClientHttpRequestFactory) ReflectionTestUtils.getField(builder, "requestFactory");
        for (var method : new HttpMethod[] {HttpMethod.GET, HttpMethod.POST}) {
            var request = factory.createRequest(URI.create("https://example.invalid/"), method);
            var connection = (HttpURLConnection) ReflectionTestUtils.getField(request, "connection");
            assertEquals(3_000, connection.getConnectTimeout());
            assertEquals(10_000, connection.getReadTimeout());
        }
    }
}
