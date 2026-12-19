package top.aiolife.record.service.impl;

import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.http.HttpMethod;
import top.aiolife.core.exception.ApiException;
import top.aiolife.record.config.ThirdPartyRestClientConfig;
import top.aiolife.system.service.IntegrationSystemConfigService;
import top.aiolife.system.service.IntegrationSystemConfigService.MbtiSnapshot;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.anything;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class MbtiRuntimeConfigTest {
    private static final JsonMapper JSON = JsonMapper.builderWithJackson2Defaults().build();

    @Test void testCall_下一次请求使用新地址密钥且清除后停止调用() {
        var config = mock(IntegrationSystemConfigService.class);
        var http = ThirdPartyRestClientConfig.builder();
        var server = MockRestServiceServer.bindTo(http).build();
        var service = new MbtiResultServiceImpl(http.build(), config, JSON);
        when(config.mbti()).thenReturn(new MbtiSnapshot("first-key", "https://first.example.com"));
        server.expect(requestTo("https://first.example.com/v1/new_test?api_key=first-key&lang=cn"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"data\":{\"test_id\":\"first-test\",\"test_url\":\"https://test.example.com\"}}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://second.example.com/v1/check_test?api_key=second%26key&test_id=test%26id"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"data\":{\"prediction\":\"INTJ\"}}", MediaType.APPLICATION_JSON));
        assertEquals("first-test", service.createTest().get("testId"));
        when(config.mbti()).thenReturn(new MbtiSnapshot("second&key", "https://second.example.com"));
        assertEquals("INTJ", service.checkTest("test&id").get("mbtiType"));
        when(config.mbti()).thenReturn(new MbtiSnapshot("", "https://second.example.com"));
        var missingKey = assertThrows(ApiException.class, service::createTest);
        assertTrue(missingKey.getMessage().contains("MBTI API Key"));
        assertEquals(false, service.checkTest("any").get("success"));
        server.verify();
    }

    @Test void testError_上游错误不泄露携带密钥的请求地址() {
        var config = mock(IntegrationSystemConfigService.class);
        when(config.mbti()).thenReturn(new MbtiSnapshot("synthetic-secret", "https://api.example.com"));
        var http = ThirdPartyRestClientConfig.builder();
        var server = MockRestServiceServer.bindTo(http).build();
        server.expect(anything()).andRespond(request -> { throw new IOException(request.getURI().toString()); });
        var error = assertThrows(ApiException.class, () ->
                new MbtiResultServiceImpl(http.build(), config, JSON).createTest());
        assertFalse(error.getMessage().contains("synthetic-secret"));
        assertFalse(error.toString().contains("synthetic-secret"));
        server.verify();
    }
}
