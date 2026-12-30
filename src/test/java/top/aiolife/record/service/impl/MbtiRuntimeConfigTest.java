package top.aiolife.record.service.impl;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.core.exception.ApiException;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.record.api.MbtiController;
import top.aiolife.record.config.ThirdPartyRestClientConfig;
import top.aiolife.record.pojo.entity.MbtiResultEntity;
import top.aiolife.record.pojo.req.MbtiResultSaveReq;
import top.aiolife.system.service.IntegrationSystemConfigService;
import top.aiolife.system.service.IntegrationSystemConfigService.MbtiSnapshot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.anything;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class MbtiRuntimeConfigTest {
    private static final JsonMapper JSON =
            JsonMapper.builderWithJackson2Defaults().build();

    private final RedisUtil redis = mock(RedisUtil.class);

    @Test
    void testCall_下一次请求使用新地址密钥且清除后停止调用() {
        var config = mock(IntegrationSystemConfigService.class);
        var http = ThirdPartyRestClientConfig.builder();
        var server = MockRestServiceServer.bindTo(http).build();
        var service = new MbtiResultServiceImpl(http.build(), config, JSON, redis);
        when(config.mbti()).thenReturn(new MbtiSnapshot("first-key", "https://first.example.com"));
        server.expect(requestTo("https://first.example.com/v1/new_test?api_key=first-key&lang=cn"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(
                        "{\"data\":{\"test_id\":\"test&id\",\"test_url\":\"https://test.example.com\"}}",
                        MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://second.example.com/v1/check_test?api_key=second%26key&test_id=test%26id"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"data\":{\"prediction\":\"INTJ\"}}", MediaType.APPLICATION_JSON));
        when(redis.setIfAbsent("mbti:test:owner:test&id", "1", 7, TimeUnit.DAYS))
                .thenReturn(true);
        when(redis.get("mbti:test:owner:test&id")).thenReturn("1");
        var controller = new MbtiController(service);
        assertEquals("test&id", controller.createTest("1").getData().get("testId"));
        when(config.mbti()).thenReturn(new MbtiSnapshot("second&key", "https://second.example.com"));
        assertEquals("INTJ", controller.checkTest("1", "test&id").getData().get("mbtiType"));
        when(config.mbti()).thenReturn(new MbtiSnapshot("", "https://second.example.com"));
        var missingKey = assertThrows(ApiException.class, () -> service.createTest(1));
        assertTrue(missingKey.getMessage().contains("MBTI API Key"));
        assertEquals(false, service.checkTest(1, "test&id").get("success"));
        server.verify();
    }

    @Test
    void testError_上游错误不泄露携带密钥的请求地址() {
        var config = mock(IntegrationSystemConfigService.class);
        when(config.mbti()).thenReturn(new MbtiSnapshot("synthetic-secret", "https://api.example.com"));
        var http = ThirdPartyRestClientConfig.builder();
        var server = MockRestServiceServer.bindTo(http).build();
        server.expect(anything()).andRespond(request -> {
            throw new IOException(request.getURI().toString());
        });
        var error = assertThrows(
                ApiException.class, () -> new MbtiResultServiceImpl(http.build(), config, JSON, redis).createTest(1));
        assertFalse(error.getMessage().contains("synthetic-secret"));
        assertFalse(error.toString().contains("synthetic-secret"));
        server.verify();
    }

    @Test
    void testOwner_他人和缺失归属统一拒绝查询及保存且不访问上游() {
        var config = mock(IntegrationSystemConfigService.class);
        var http = ThirdPartyRestClientConfig.builder();
        var server = MockRestServiceServer.bindTo(http).build();
        var controller = new MbtiController(new MbtiResultServiceImpl(http.build(), config, JSON, redis));
        when(redis.get("mbti:test:owner:owned")).thenReturn("1");
        String reason = null;
        for (String id : new String[] {"owned", "expired", "", null}) {
            var req = new MbtiResultSaveReq();
            req.setTestId(id);
            var query = assertThrows(ResponseStatusException.class, () -> controller.checkTest("2", id));
            var save = assertThrows(ResponseStatusException.class, () -> controller.saveResult("2", req));
            if (reason == null) {
                reason = query.getReason();
            }
            assertEquals(HttpStatus.FORBIDDEN, query.getStatusCode());
            assertEquals(HttpStatus.FORBIDDEN, save.getStatusCode());
            assertEquals(reason, query.getReason());
            assertEquals(reason, save.getReason());
        }
        verifyNoInteractions(config);
        server.verify();
    }

    @Test
    void testCreate_第三方重复编号不能覆盖原归属() {
        var config = mock(IntegrationSystemConfigService.class);
        when(config.mbti()).thenReturn(new MbtiSnapshot("key", "https://api.example.com"));
        var http = ThirdPartyRestClientConfig.builder();
        var server = MockRestServiceServer.bindTo(http).build();
        server.expect(anything()).andRespond(withSuccess("""
                {"data":{"test_id":"duplicate"}}
                """, MediaType.APPLICATION_JSON));
        var service = new MbtiResultServiceImpl(http.build(), config, JSON, redis);
        assertThrows(ApiException.class, () -> service.createTest(2));
        verify(redis).setIfAbsent("mbti:test:owner:duplicate", "2", 7, TimeUnit.DAYS);
        server.verify();
    }

    @Test
    void testSave_本人可以将测试结果保存到本人历史() {
        when(redis.get("mbti:test:owner:owned")).thenReturn("1");
        var service = spy(new MbtiResultServiceImpl(
                ThirdPartyRestClientConfig.builder().build(), mock(IntegrationSystemConfigService.class), JSON, redis));
        doReturn(null).when(service).getOne(any());
        doReturn(true).when(service).save(any(MbtiResultEntity.class));
        var req = new MbtiResultSaveReq();
        req.setTestId("owned");
        req.setMbtiType("INTJ");
        new MbtiController(service).saveResult("1", req);
        var saved = ArgumentCaptor.forClass(MbtiResultEntity.class);
        verify(service).save(saved.capture());
        assertEquals(1L, saved.getValue().getUserId());
        assertEquals("owned", saved.getValue().getTestId());
        assertEquals("INTJ", saved.getValue().getMbtiType());
    }
}
