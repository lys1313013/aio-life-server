package top.aiolife.mcp.auth;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaHolder;
import cn.dev33.satoken.context.SaTokenContextForThreadLocal;
import cn.dev33.satoken.context.SaTokenContextForThreadLocalStaff;
import cn.dev33.satoken.stp.StpUtil;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import top.aiolife.sso.util.SecondaryLockSession;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

class McpSaTokenScopeTest {

    @Test
    void REST调用未传入独立身份时沿用请求且工具异常不清除调用方状态() throws Exception {
        var request = new ServletRequestAttributes(new MockHttpServletRequest());
        try (var manager = mockStatic(SaManager.class, CALLS_REAL_METHODS)) {
            manager.when(SaManager::getSaTokenContext).thenReturn(new SaTokenContextForThreadLocal());
            McpSaTokenScope.runWithContext(31L, "caller", request, () -> {
                var caller = SaHolder.getStorage();
                // /mcp/tools/call 已在当前请求完成鉴权，调用器不额外传入身份或会话。
                var failure = new IOException("工具失败");
                var thrown = assertThrows(
                        IOException.class,
                        () -> McpSaTokenScope.runWithContext(null, null, null, () -> {
                            assertSame(request, RequestContextHolder.getRequestAttributes());
                            assertSame(caller, SaHolder.getStorage());
                            assertEquals(31L, StpUtil.getLoginIdAsLong());
                            assertEquals("caller", SecondaryLockSession.currentHash());
                            throw failure;
                        }));
                assertSame(failure, thrown);
                assertSame(caller, SaHolder.getStorage());
                assertEquals(31L, StpUtil.getLoginIdAsLong());
                assertEquals("caller", SecondaryLockSession.currentHash());
                return null;
            });
        }
    }

    @Test
    void 工作线程嵌套调用隔离身份和会话且异常后恢复外层请求() throws Exception {
        var previousBox = SaTokenContextForThreadLocalStaff.getModelBoxOrNull();
        var previousAttributes = RequestContextHolder.getRequestAttributes();
        var outer = new ServletRequestAttributes(new MockHttpServletRequest());
        var inner = new ServletRequestAttributes(new MockHttpServletRequest());
        try (var manager = mockStatic(SaManager.class, CALLS_REAL_METHODS)) {
            manager.when(SaManager::getSaTokenContext).thenReturn(new SaTokenContextForThreadLocal());
            SaTokenContextForThreadLocalStaff.clearModelBox();
            String result = McpSaTokenScope.runWithContext(11L, "outer", outer, () -> {
                var outerBox = SaTokenContextForThreadLocalStaff.getModelBox();
                assertEquals("/mcp", SaHolder.getRequest().getRequestPath());
                var failure = new IOException("工具失败");
                var thrown = assertThrows(
                        IOException.class,
                        () -> McpSaTokenScope.runWithContext(22L, null, inner, () -> {
                            assertNotSame(outerBox.getStorage(), SaHolder.getStorage());
                            assertSame(inner, RequestContextHolder.getRequestAttributes());
                            assertEquals(22L, StpUtil.getLoginIdAsLong());
                            assertNull(SecondaryLockSession.currentHash());
                            throw failure;
                        }));
                assertSame(failure, thrown);
                assertSame(outerBox, SaTokenContextForThreadLocalStaff.getModelBox());
                assertSame(outer, RequestContextHolder.getRequestAttributes());
                assertEquals(11L, StpUtil.getLoginIdAsLong());
                return SecondaryLockSession.currentHash();
            });
            assertEquals("outer", result);
            assertNull(SaTokenContextForThreadLocalStaff.getModelBoxOrNull());
            assertSame(previousAttributes, RequestContextHolder.getRequestAttributes());
        } finally {
            if (previousBox == null) {
                SaTokenContextForThreadLocalStaff.clearModelBox();
            } else {
                SaTokenContextForThreadLocalStaff.modelBoxThreadLocal.set(previousBox);
            }
        }
    }

    @Test
    void 同一Servlet请求中嵌套执行后恢复临时身份和会话摘要() throws Exception {
        var request = new ServletRequestAttributes(new MockHttpServletRequest());
        try (var manager = mockStatic(SaManager.class, CALLS_REAL_METHODS)) {
            manager.when(SaManager::getSaTokenContext).thenReturn(new SaTokenContextForThreadLocal());
            var previousBox = SaTokenContextForThreadLocalStaff.getModelBoxOrNull();
            McpSaTokenScope.runWithContext(11L, "outer", request, () -> {
                var outerStorage = SaHolder.getStorage();
                outerStorage.set("caller", "outer");
                McpSaTokenScope.runWithContext(22L, null, request, () -> {
                    assertNull(SaHolder.getStorage().get("caller"));
                    assertEquals(22L, StpUtil.getLoginIdAsLong());
                    assertNull(SecondaryLockSession.currentHash());
                    return null;
                });
                assertEquals(11L, StpUtil.getLoginIdAsLong());
                assertEquals("outer", SecondaryLockSession.currentHash());
                assertSame(outerStorage, SaHolder.getStorage());
                assertEquals("outer", SaHolder.getStorage().get("caller"));
                return null;
            });
            assertSame(previousBox, SaTokenContextForThreadLocalStaff.getModelBoxOrNull());
            assertNull(request.getRequest().getAttribute(SecondaryLockSession.MCP_SESSION_HASH));
        }
    }
}
