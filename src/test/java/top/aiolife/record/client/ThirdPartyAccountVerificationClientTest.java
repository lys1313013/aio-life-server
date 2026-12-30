package top.aiolife.record.client;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import top.aiolife.record.service.ICsdnService;
import top.aiolife.record.weread.WereadClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ThirdPartyAccountVerificationClientTest {
    private static final String SHANBAY_KEY = "osb_pat_" + "x".repeat(43);
    private MockRestServiceServer server;
    private ThirdPartyAccountVerificationClient verifier;

    @BeforeEach
    void setUp() {
        var builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        verifier = new ThirdPartyAccountVerificationClient(
                mock(DoubanAccountClient.class),
                mock(DuolingoClient.class),
                mock(ICsdnService.class),
                mock(WereadClient.class),
                new ShanbayOpenApiClient(builder.clone()),
                builder);
    }

    @Test
    void verifyGithub_可查询公开账号并校验凭证归属() {
        server.expect(requestTo("https://api.github.com/users/demo-user"))
                .andExpect(headerDoesNotExist(HttpHeaders.AUTHORIZATION))
                .andRespond(withSuccess(
                        "{\"login\":\"Demo-User\"}", MediaType.parseMediaType("application/vnd.github+json")));
        server.expect(requestTo("https://api.github.com/user"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer ghp_fixture"))
                .andRespond(withSuccess("{\"login\":\"another-user\"}", MediaType.APPLICATION_JSON));

        assertEquals("Demo-User", verifier.verify("github", "demo-user", null));
        assertEquals(
                "GitHub Token 所属账号与填写的用户名不一致",
                assertThrows(
                                IllegalArgumentException.class,
                                () -> verifier.verify("github", "demo-user", "ghp_fixture"))
                        .getMessage());
        server.verify();
    }

    @Test
    void verifyGithub_失效凭证不返回上游正文() {
        server.expect(requestTo("https://api.github.com/user"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).body("ghp_fixture"));
        assertEquals(
                "GitHub Token 无效或已过期",
                assertThrows(
                                IllegalArgumentException.class,
                                () -> verifier.verify("github", "demo-user", "ghp_fixture"))
                        .getMessage());
        server.verify();
    }

    @Test
    void verifyLeetcode_公开资料为空时拒绝验证() {
        server.expect(requestTo("https://leetcode.cn/graphql/"))
                .andExpect(jsonPath("$.variables.userSlug").value("missing-user"))
                .andRespond(withSuccess("{\"data\":{\"userProfilePublicProfile\":null}}", MediaType.APPLICATION_JSON));
        assertThrows(IllegalArgumentException.class, () -> verifier.verify("leetcode", "missing-user", null));
        server.verify();
    }

    @Test
    void verifyShanbay_只用密钥查询授权账号且不透传上游错误() {
        server.expect(requestTo("https://openapi.shanbay.com/bayuser/user"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + SHANBAY_KEY))
                .andRespond(withSuccess("{\"id\":\"example\",\"username\":\"learner\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://openapi.shanbay.com/bayuser/user"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).body(SHANBAY_KEY));

        assertThrows(IllegalArgumentException.class, () -> verifier.verify("shanbay", "legacy-id", null));
        assertEquals("learner", verifier.verify("shanbay", "ignored", SHANBAY_KEY));
        assertEquals(
                "扇贝 API Key 无效或已过期",
                assertThrows(IllegalArgumentException.class, () -> verifier.verify("shanbay", null, SHANBAY_KEY))
                        .getMessage());
        server.verify();
    }

    @Test
    void verifyWeread_空书架可验证且拒绝异常格式() {
        var weread = new WereadClient(RestClient.builder().requestInterceptor((request, body, execution) -> {
            String authorization = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
            String json = "Bearer wrk-empty".equals(authorization) ? "{\"books\":[]}" : "{}";
            var response = new MockClientHttpResponse(json.getBytes(StandardCharsets.UTF_8), HttpStatus.OK);
            response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
            return response;
        }));

        weread.verifyKey("wrk-empty");
        assertThrows(IllegalStateException.class, () -> weread.verifyKey("wrk-malformed"));
    }
}
