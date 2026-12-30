package top.aiolife.record.client;

import java.net.http.HttpClient;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;
import top.aiolife.record.pojo.entity.UserThirdPartyAccountEntity;

/** 只读查询绑定账号的数据。上游失败返回未知，避免把错误正文、账号或令牌写入日志。 */
@Component
public class GithubAchievementClient {
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private final RestClient client;

    @Autowired
    public GithubAchievementClient() {
        this(builder());
    }

    private static RestClient.Builder builder() {
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        return RestClient.builder().requestFactory(factory);
    }

    GithubAchievementClient(RestClient.Builder builder) {
        client = builder.baseUrl("https://api.github.com")
                .defaultHeader(HttpHeaders.ACCEPT, "application/vnd.github+json")
                .defaultHeader(HttpHeaders.USER_AGENT, "aio-life-server")
                .defaultHeader("X-GitHub-Api-Version", "2022-11-28")
                .configureMessageConverters(c -> c.withJsonConverter(ThirdPartyJson.converter()))
                .build();
    }

    public JsonNode commits(UserThirdPartyAccountEntity binding, LocalDate from, int page) {
        String login = binding.getPlatformUsername().strip();
        if (!login.matches("[A-Za-z0-9_-]{1,100}") || page < 1 || page > 10) {
            return null;
        }
        String qualifier = "author:" + login
                + (from == null
                        ? ""
                        : " committer-date:>=" + from.atStartOfDay(ZONE).toInstant());
        return request(() -> client.get()
                .uri("/search/commits?q={q}&sort=committer-date&order=asc&per_page=100&page={page}", qualifier, page)
                .headers(h -> {
                    if (StringUtils.hasText(binding.getAccessToken())) {
                        h.setBearerAuth(binding.getAccessToken());
                    }
                })
                .retrieve()
                .body(JsonNode.class));
    }

    public JsonNode profile(UserThirdPartyAccountEntity binding) {
        return query(binding, """
                query($login:String!) {
                  user(login:$login) { id contributionsCollection { contributionYears } }
                }
                """, Map.of());
    }

    /** 每个别名只查询一个自然年，返回的首尾整周另按平台日期精确过滤。 */
    public JsonNode calendars(UserThirdPartyAccountEntity binding, List<Integer> years) {
        var query = new StringBuilder("query($login:String!){user(login:$login){");
        for (int year : years) {
            query.append("""
                    y%d: contributionsCollection(from:"%d-01-01T00:00:00Z",to:"%d-12-31T23:59:59Z"){
                      contributionCalendar { weeks { contributionDays { date contributionCount } } }
                    }
                    """.formatted(year, year, year));
        }
        return query(binding, query.append("}}").toString(), Map.of());
    }

    public JsonNode projects(UserThirdPartyAccountEntity binding, String authorId, String after) {
        Map<String, Object> params = new HashMap<>();
        params.put("author", authorId);
        params.put("after", after);
        return query(binding, """
                query($login:String!, $author:ID!, $after:String) {
                  user(login:$login) {
                    repositories(first:50, after:$after, privacy:PUBLIC, isFork:false, ownerAffiliations:[OWNER]) {
                      pageInfo { hasNextPage endCursor }
                      nodes {
                        id owner { id } isFork isPrivate licenseInfo { spdxId }
                        defaultBranchRef {
                          target { ... on Commit { history(first:1, author:{id:$author}) { nodes { oid } } } }
                        }
                      }
                    }
                  }
                }
                """, params);
    }

    private JsonNode query(UserThirdPartyAccountEntity binding, String query, Map<String, Object> variables) {
        if (!StringUtils.hasText(binding.getAccessToken())) {
            return null;
        }
        var params = new HashMap<>(variables);
        params.put("login", binding.getPlatformUsername().strip());
        JsonNode result = request(() -> client.post()
                .uri("/graphql")
                .headers(h -> h.setBearerAuth(binding.getAccessToken()))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("query", query, "variables", params))
                .retrieve()
                .body(JsonNode.class));
        return result == null || !result.at("/data/user").isObject() ? null : result.at("/data/user");
    }

    private static JsonNode request(Supplier<JsonNode> query) {
        try {
            JsonNode result = query.get();
            return result == null || !result.isObject() || result.has("errors") ? null : result;
        } catch (RestClientException unavailable) {
            return null;
        }
    }
}
