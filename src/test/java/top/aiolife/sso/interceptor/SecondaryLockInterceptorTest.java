package top.aiolife.sso.interceptor;

import cn.dev33.satoken.stp.StpUtil;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import top.aiolife.config.JsonConfig;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.sso.service.SecondaryLockMenuResolver;
import top.aiolife.sso.util.RequestLoginContext;
import top.aiolife.sso.util.SecondaryLockSession;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SecondaryLockInterceptorTest {
    @Test
    void testLock_复用认证身份后仍检查菜单锁及解锁状态() throws Exception {
        var menu = mock(SecondaryLockMenuResolver.class);
        var redis = mock(RedisUtil.class);
        var interceptor = new SecondaryLockInterceptor(menu, redis, JsonConfig.apiMapper());
        var request = new MockHttpServletRequest("GET", "/api/timeRecord/recommendNext");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        try (var stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
            stp.when(StpUtil::getTokenValue).thenReturn("session-a");
            RequestLoginContext.checkLogin();
            when(menu.findMatchedPaths(7L, "/timeRecord/recommendNext")).thenReturn(Set.of("/timeRecord"));
            String unlockKey =
                    SecondaryLockSession.unlockKey(7L, SecondaryLockSession.hash("session-a"), "/timeRecord");
            when(redis.hasKey(unlockKey)).thenReturn(false, true);
            var response = new MockHttpServletResponse();
            assertFalse(interceptor.preHandle(request, response, new Object()));
            assertTrue(response.getContentAsString().contains("需要二级密码验证"));
            assertTrue(interceptor.preHandle(request, new MockHttpServletResponse(), new Object()));
            stp.verify(StpUtil::getLoginIdAsLong, times(1));
            verify(redis, times(2)).hasKey(unlockKey);
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }
}
