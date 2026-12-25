package top.aiolife.mcp.config;

import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.async.DeferredResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class McpSseListenersTest {

    private final ApplicationContext application = mock(ApplicationContext.class);
    private final McpSseListeners listeners = new McpSseListeners(application);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final ServletWebRequest webRequest = new ServletWebRequest(request);

    private DeferredResult<Void> listen() {
        var result = new DeferredResult<Void>();
        listeners.preProcess(webRequest, result);
        return result;
    }

    @Test
    void 跳过已移除和并发结束的监听且回切后仍可重新监听() {
        var removed = listen();
        listeners.afterCompletion(webRequest, removed);
        listen().setResult(null);
        var first = listen();
        var second = listen();
        assertEquals(2, listeners.drain());
        assertFalse(removed.hasResult());
        assertTrue(first.hasResult());
        assertTrue(second.hasResult());
        assertEquals(0, listeners.drain());
        assertFalse(listen().hasResult());
    }

    @Test
    void 单个异步请求已失效不妨碍其余监听结束() {
        listen().setResultHandler(value -> {
            throw new IllegalStateException("请求已结束");
        });
        var active = listen();
        assertEquals(1, listeners.drain());
        assertTrue(active.hasResult());
    }

    @Test
    void 只在主应用关闭时结束现有和迟到的监听() {
        var active = listen();
        listeners.onShutdown(new ContextClosedEvent(mock(ApplicationContext.class)));
        assertFalse(active.hasResult());
        listeners.onShutdown(new ContextClosedEvent(application));
        assertTrue(active.hasResult());
        assertTrue(listen().hasResult());
    }

    @Test
    void 管理操作拒绝非回环连接和浏览器来源() {
        var endpoint = new McpDrainEndpoint(listeners, request);
        var active = listen();
        request.setLocalAddr("127.0.0.1");
        request.setRemoteAddr("192.0.2.1");
        request.addHeader("X-Forwarded-For", "127.0.0.1");
        assertEquals(404, endpoint.drain().getStatus());
        request.setLocalAddr("192.0.2.2");
        request.setRemoteAddr("127.0.0.1");
        assertEquals(404, endpoint.drain().getStatus());
        request.setLocalAddr("127.0.0.1");
        request.addHeader("Origin", "https://example.org");
        assertEquals(404, endpoint.drain().getStatus());
        assertFalse(active.hasResult());
        request.removeHeader("Origin");
        assertEquals(1, endpoint.drain().getBody());
        assertTrue(active.hasResult());
    }
}
