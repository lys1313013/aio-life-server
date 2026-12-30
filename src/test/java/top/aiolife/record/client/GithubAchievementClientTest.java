package top.aiolife.record.client;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import top.aiolife.record.pojo.entity.UserThirdPartyAccountEntity;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GithubAchievementClientTest {
    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo(builder).build();
    private final GithubAchievementClient client = new GithubAchievementClient(builder);
    private final UserThirdPartyAccountEntity account = UserThirdPartyAccountEntity.builder()
            .platform("github")
            .platformUsername("test-user")
            .accessToken("example")
            .build();

    @Test
    void 提交历史使用北京时间零点续查() {
        server.expect(requestTo(containsString("/search/commits?")))
                .andExpect(requestTo(containsString("2025-12-31T16%3A00%3A00Z")))
                .andExpect(requestTo(containsString("sort=committer-date&order=asc&per_page=100&page=2")))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer example"))
                .andRespond(withSuccess("{\"items\":[],\"total_count\":0}", MediaType.APPLICATION_JSON));
        assertEquals(
                0,
                client.commits(account, LocalDate.of(2026, 1, 1), 2)
                        .path("total_count")
                        .intValue());
        server.verify();
    }

    @Test
    void 自然年范围与仓库本人提交过滤由服务端构造() {
        server.expect(requestTo("https://api.github.com/graphql"))
                .andExpect(jsonPath("$.query", containsString("2024-01-01T00:00:00Z")))
                .andExpect(jsonPath("$.query", containsString("2025-12-31T23:59:59Z")))
                .andExpect(jsonPath("$.variables.login").value("test-user"))
                .andRespond(withSuccess("{\"data\":{\"user\":{\"id\":\"abc\"}}}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.github.com/graphql"))
                .andExpect(jsonPath("$.variables.author").value("abc"))
                .andExpect(jsonPath("$.query", containsString("privacy:PUBLIC, isFork:false")))
                .andExpect(jsonPath("$.query", containsString("history(first:1, author:{id:$author})")))
                .andRespond(withSuccess("{\"data\":{\"user\":{}},\"errors\":[{}]}", MediaType.APPLICATION_JSON));
        assertEquals(
                "abc", client.calendars(account, List.of(2024, 2025)).path("id").asString());
        assertNull(client.projects(account, "abc", null));
        server.verify();
    }

    @Test
    void 上游错误不暴露详情_无令牌不请求日历_用户名禁止追加搜索条件() {
        server.expect(requestTo("https://api.github.com/graphql"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN).body("private upstream message"));
        assertNull(client.profile(account));
        account.setAccessToken(null);
        assertNull(client.profile(account));
        account.setPlatformUsername("test-user author:other");
        assertNull(client.commits(account, null, 1));
        server.verify();
    }
}
