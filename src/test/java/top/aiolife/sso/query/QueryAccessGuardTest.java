package top.aiolife.sso.query;

import cn.dev33.satoken.context.SaHolder;
import cn.dev33.satoken.context.model.SaStorage;
import cn.dev33.satoken.stp.StpUtil;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class QueryAccessGuardTest {
    private final QueryAccessGuard guard = new QueryAccessGuard();

    @Test
    void 显式凭据必须匹配当前会话且不能使用切换身份() {
        var storage = mock(SaStorage.class);
        try (var holder = mockStatic(SaHolder.class);
                var stp = mockStatic(StpUtil.class)) {
            holder.when(SaHolder::getStorage).thenReturn(storage);
            stp.when(StpUtil::getTokenValue).thenReturn("fixture");
            var request = new MockHttpServletRequest();
            assertDenied(request);
            for (String header : new String[] {"Basic fixture", "Bearer ", "Bearer mismatch"}) {
                request.removeHeader("Authorization");
                request.addHeader("Authorization", header);
                assertDenied(request);
            }
            request.removeHeader("Authorization");
            request.addHeader("Authorization", "Bearer fixture");
            assertEquals("fixture", guard.requireSessionToken(request));
            assertFalse(guard.requireQueryCredential(request).apiKey());
            stp.when(StpUtil::isSwitch).thenReturn(true);
            assertDenied(request);
        }
    }

    @Test
    void 已验证的ApiKey仅允许内部查询且不在字符串中显示凭据() {
        var storage = mock(SaStorage.class);
        when(storage.get("IS_API_KEY_AUTH")).thenReturn(true);
        try (var holder = mockStatic(SaHolder.class)) {
            holder.when(SaHolder::getStorage).thenReturn(storage);
            var request = new MockHttpServletRequest();
            assertDenied(request);
            request.addHeader("Authorization", "Bearer fixture-key");
            var credential = guard.requireQueryCredential(request);
            assertTrue(credential.apiKey());
            assertEquals("fixture-key", credential.token());
            assertFalse(credential.toString().contains("fixture-key"));
            assertThrows(ResponseStatusException.class, () -> guard.requireSessionToken(request));
        }
    }

    private void assertDenied(MockHttpServletRequest request) {
        assertEquals(
                HttpStatus.FORBIDDEN,
                assertThrows(ResponseStatusException.class, () -> guard.requireSessionToken(request))
                        .getStatusCode());
        assertEquals(
                HttpStatus.FORBIDDEN,
                assertThrows(ResponseStatusException.class, () -> guard.requireQueryCredential(request))
                        .getStatusCode());
    }
}
