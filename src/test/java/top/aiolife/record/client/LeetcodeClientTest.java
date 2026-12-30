package top.aiolife.record.client;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import top.aiolife.record.config.ThirdPartyRestClientConfig;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class LeetcodeClientTest {
    private final RestClient.Builder builder = ThirdPartyRestClientConfig.builder();
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo(builder).build();
    private final LeetcodeClient client = new LeetcodeClient(builder.build());

    @Test
    void 每日一题使用默认端点() {
        server.expect(requestTo(LeetcodeClient.url))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.query", containsString("query questionOfToday")))
                .andRespond(withSuccess("""
                        {"data":{"todayRecord":[{"question":{"titleSlug":"two-sum"}}]}}
                        """, MediaType.APPLICATION_JSON));
        assertEquals(
                "two-sum",
                client.getTodayRecord()
                        .getData()
                        .getTodayRecord()
                        .getFirst()
                        .getQuestion()
                        .getTitleSlug());
        server.verify();
    }

    @Test
    void 题目详情传递变量并忽略上游额外字段() {
        server.expect(requestTo(LeetcodeClient.url))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.query", containsString("query questionData")))
                .andExpect(jsonPath("$.variables.titleSlug").value("two-sum"))
                .andRespond(withSuccess("""
                        {"data":{"question":{"questionId":"1","translatedTitle":"两数之和","difficulty":"Easy"}}}
                        """, MediaType.APPLICATION_JSON));
        assertEquals(
                "两数之和",
                client.getQuestionData("two-sum").getData().getQuestion().getTranslatedTitle());
        server.verify();
    }

    @Test
    void 用户日历使用独立端点() {
        server.expect(requestTo(LeetcodeClient.url + "noj-go/"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.query", containsString("query userProfileCalendar")))
                .andExpect(jsonPath("$.variables.userSlug").value("test-user"))
                .andRespond(withSuccess("""
                        {"data":{"userCalendar":{"streak":7}}}
                        """, MediaType.APPLICATION_JSON));
        assertEquals(
                7,
                client.getUserCalendar("test-user").getData().getUserCalendar().getStreak());
        server.verify();
    }

    @Test
    void 上游错误状态继续抛出异常() {
        server.expect(requestTo(LeetcodeClient.url)).andRespond(withServerError());
        assertThrows(RestClientResponseException.class, client::getTodayRecord);
        server.verify();
    }
}
