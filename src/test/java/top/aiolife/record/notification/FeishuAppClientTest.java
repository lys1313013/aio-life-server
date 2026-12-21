package top.aiolife.record.notification;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;
import top.aiolife.support.RedisReadFixture;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class FeishuAppClientTest {

    private final FeishuAppClient client = new FeishuAppClient(JsonMapper.builderWithJackson2Defaults().build(),
            RedisReadFixture.cache(), new NotificationCryptoService("synthetic-test-master-key"));

    @Test
    @SuppressWarnings("unchecked")
    void 令牌跨实例复用且提前一分钟过期并隔离凭据变更() throws Exception {
        var clock = new AtomicLong();
        var shared = RedisReadFixture.cache(clock::get);
        var crypto = new NotificationCryptoService("synthetic-test-master-key");
        var json = JsonMapper.builderWithJackson2Defaults().build();
        var first = new FeishuAppClient(json, shared, crypto);
        var second = new FeishuAppClient(json, shared, crypto);
        var http = mock(HttpClient.class);
        ReflectionTestUtils.setField(first, "httpClient", http);
        ReflectionTestUtils.setField(second, "httpClient", http);
        HttpResponse<String> token = mock(HttpResponse.class);
        when(token.statusCode()).thenReturn(200);
        when(token.body()).thenReturn("""
                {"code":0,"tenant_access_token":"fixture","expire":120}
                """);
        HttpResponse<String> scopes = mock(HttpResponse.class);
        when(scopes.statusCode()).thenReturn(200);
        when(scopes.body()).thenReturn("""
                {"code":0,"data":{"user_ids":[],"has_more":false}}
                """);
        when(http.<String>send(any(HttpRequest.class), any())).thenAnswer(call ->
                "POST".equals(call.<HttpRequest>getArgument(0).method()) ? token : scopes);
        first.verifyCredentials("cli_test", "fixture-a");
        second.listVisibleRecipients("cli_test", "fixture-a");
        verify(http, times(1)).send(argThat(req -> "POST".equals(req.method())), any());
        clock.set(Duration.ofSeconds(60).toNanos());
        second.listVisibleRecipients("cli_test", "fixture-a");
        first.listVisibleRecipients("cli_test", "fixture-b");
        first.verifyCredentials("cli_test", "fixture-b");
        verify(http, times(4)).send(argThat(req -> "POST".equals(req.method())), any());
    }

    @Test
    void validateAppId_接受标准AppId() {
        assertDoesNotThrow(() -> client.validateAppId("cli_example123"));
    }

    @Test
    void validateAppId_拒绝非法AppId() {
        assertThrows(IllegalArgumentException.class, () -> client.validateAppId("example123"));
    }

    @Test
    void validateOpenId_接受标准OpenId() {
        assertDoesNotThrow(() -> client.validateOpenId("ou_example1234567890"));
    }

    @Test
    void validateOpenId_拒绝空值() {
        assertThrows(IllegalArgumentException.class, () -> client.validateOpenId(""));
    }

    @Test
    void validateOpenId_拒绝非OpenId标识() {
        assertThrows(IllegalArgumentException.class, () -> client.validateOpenId("user@example.com"));
    }
}
