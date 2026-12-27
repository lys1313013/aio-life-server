package top.aiolife.record.client;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.stereotype.Component;

/** 第三方授权请求使用 JDK 默认信任库及主机名校验，禁止跨地址转发凭据。 */
@Component
public class PlatformHttpClient {
    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    public HttpResponse<String> send(HttpRequest.Builder request) {
        var outbound = request.timeout(Duration.ofSeconds(10)).build();
        if (!"https".equalsIgnoreCase(outbound.uri().getScheme())) {
            throw new IllegalArgumentException("第三方接口必须使用 HTTPS");
        }
        try {
            return client.send(outbound, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("第三方请求被中断", e);
        } catch (IOException e) {
            throw new IllegalStateException("第三方服务暂时无法访问，请稍后重试", e);
        }
    }
}
