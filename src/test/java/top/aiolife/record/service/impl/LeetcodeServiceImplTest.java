package top.aiolife.record.service.impl;

import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.record.client.LeetcodeClient;
import top.aiolife.record.config.ThirdPartyRestClientConfig;
import top.aiolife.record.pojo.entity.UserThirdPartyAccountEntity;
import top.aiolife.record.service.IUserThirdPartyAccountService;
import top.aiolife.sso.pojo.entity.UserEntity;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class LeetcodeServiceImplTest {
    private final IUserThirdPartyAccountService binds = mock(IUserThirdPartyAccountService.class);
    private final RedisUtil redis = mock(RedisUtil.class);
    private final RestClient.Builder builder = ThirdPartyRestClientConfig.builder();
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo(builder).build();
    private final LeetcodeServiceImpl service = spy(new LeetcodeServiceImpl(
            binds,
            redis,
            new LeetcodeClient(builder.build()),
            JsonMapper.builderWithJackson2Defaults().build()));
    private final UserEntity user = new UserEntity();

    @Test
    void 每日一题复用共享结果且同一天只读取一次() {
        var daily = new LeetcodeServiceImpl(
                binds, redis, mock(LeetcodeClient.class), JsonMapper.builder().build());
        String key = "leetcode:cache:leetcode:today_title_slug:" + LocalDate.now(ZoneId.of("Asia/Shanghai"));
        when(redis.getObject(key, String.class)).thenReturn("two-sum");
        assertEquals("two-sum", daily.getTodayQuestionTitleSlug());
        assertEquals("two-sum", daily.getTodayQuestionTitleSlug());
        verify(redis).getObject(key, String.class);
    }

    @BeforeEach
    void setup() {
        user.setId(7L);
        var bind = new UserThirdPartyAccountEntity();
        bind.setPlatformUsername("test");
        when(binds.getBindByUserIdAndPlatform(7L, "leetcode")).thenReturn(bind);
        doReturn("two-sum").when(service).getTodayQuestionTitleSlug();
    }

    @Test
    void 每日一题仅统计当天通过且区分未知状态() {
        var zone = ZoneId.of("Asia/Shanghai");
        long midnight = LocalDate.now(zone).atStartOfDay(zone).toEpochSecond();
        expectSubmissions("null");
        expectSubmissions("[]");
        String submission = """
                [{"question":{"titleSlug":"two-sum"},"submitTime":%d}]
                """;
        expectSubmissions(submission.formatted(midnight - 1));
        expectSubmissions(submission.formatted(midnight));

        assertThrows(IllegalStateException.class, () -> service.checkToday(user));
        assertFalse(service.checkToday(user).getFirst());
        assertFalse(service.checkToday(user).getFirst());
        assertTrue(service.checkToday(user).getFirst());
        when(redis.hasKey(anyString())).thenReturn(true);
        assertTrue(service.checkToday(user).getFirst());
        server.verify();
    }

    private void expectSubmissions(String submissions) {
        server.expect(requestTo(LeetcodeClient.url + "noj-go/"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.query", containsString("query recentAcSubmissions")))
                .andExpect(jsonPath("$.variables.userSlug").value("test"))
                .andRespond(withSuccess("""
                        {"data":{"recentACSubmissions":%s}}
                        """.formatted(submissions), MediaType.APPLICATION_JSON));
    }
}
