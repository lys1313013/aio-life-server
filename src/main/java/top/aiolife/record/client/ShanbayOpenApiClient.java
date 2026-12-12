package top.aiolife.record.client;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Optional;

/** 扇贝官方 OpenAPI，仅使用用户授权的 API Key。 */
@Component
public class ShanbayOpenApiClient {
    private final RestClient client;

    @Autowired
    public ShanbayOpenApiClient() {
        this(clientBuilder());
    }

    ShanbayOpenApiClient(RestClient.Builder builder) {
        this.client = builder.baseUrl("https://openapi.shanbay.com")
                .configureMessageConverters(converters -> converters.withJsonConverter(new MappingJackson2HttpMessageConverter()))
                .build();
    }

    private static RestClient.Builder clientBuilder() {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3)).followRedirects(HttpClient.Redirect.NEVER).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        return RestClient.builder().requestFactory(factory);
    }

    public String verifyKey(String apiKey) {
        var account = get(apiKey, null, "/bayuser/user").orElseThrow();
        String username = account.path("username").textValue();
        if (!StringUtils.hasText(username)) {
            username = account.path("id").textValue();
        }
        if (!StringUtils.hasText(username) || username.length() > 128) {
            throw new IllegalStateException("扇贝账号信息异常，请稍后重试");
        }
        return username;
    }

    /** 空值表示用户还未设置当前词书。 */
    public Optional<String> currentBookId(String apiKey) {
        return get(apiKey, HttpStatus.NOT_FOUND, "/wordsapp/user_material_books/current").map(book -> {
            String bookId = book.path("materialbook_id").textValue();
            if (bookId == null || !bookId.matches("[a-z]+")) {
                throw new IllegalStateException("扇贝词书信息异常，请稍后重试");
            }
            return bookId;
        });
    }

    /** 当天首次查询可能生成学习任务，生成期间返回 412。 */
    public Optional<LearningProgress> todayProgress(String apiKey, String bookId) {
        return get(apiKey, HttpStatus.PRECONDITION_FAILED,
                "/wordsapp/user_material_books/{bookId}/learning/statuses", bookId).map(progress -> {
            var finished = progress.path("is_finished");
            if (!finished.isBoolean()) {
                throw new IllegalStateException("扇贝学习进度异常，请稍后重试");
            }
            long learned = (long) count(progress, "a_finished_count") + count(progress, "c_finished_count");
            long planned = (long) count(progress, "a_count") + count(progress, "c_count");
            return new LearningProgress(learned, planned, count(progress, "learning_time"), finished.booleanValue());
        });
    }

    private Optional<JsonNode> get(String apiKey, HttpStatus emptyStatus, String path, Object... variables) {
        if (!StringUtils.hasText(apiKey)) {
            throw new IllegalArgumentException("请填写扇贝 API Key");
        }
        if (!apiKey.matches("osb_pat_[A-Za-z0-9_-]{43}")) {
            throw new IllegalArgumentException("扇贝 API Key 格式无效");
        }
        try {
            var result = client.get().uri(path, variables).accept(MediaType.APPLICATION_JSON)
                    .headers(headers -> headers.setBearerAuth(apiKey))
                    .retrieve().body(JsonNode.class);
            if (result == null || !result.isObject()) {
                throw unavailable();
            }
            return Optional.of(result);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().equals(emptyStatus)) {
                return Optional.empty();
            }
            if (e.getStatusCode().value() == 401) {
                throw new IllegalArgumentException("扇贝 API Key 无效或已过期");
            }
            if (e.getStatusCode().value() == 429) {
                throw new IllegalStateException("扇贝请求频繁，请稍后重试");
            }
            throw unavailable();
        } catch (RestClientException e) {
            throw unavailable();
        }
    }

    private static int count(JsonNode progress, String field) {
        var value = progress.path(field);
        if (!value.isIntegralNumber() || !value.canConvertToInt() || value.intValue() < 0) {
            throw new IllegalStateException("扇贝学习进度异常，请稍后重试");
        }
        return value.intValue();
    }

    private static IllegalStateException unavailable() {
        return new IllegalStateException("扇贝服务暂不可用，请稍后重试");
    }

    public record LearningProgress(long learnedWords, long plannedWords, int learningSeconds, boolean finished) {}
}
