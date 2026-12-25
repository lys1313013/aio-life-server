package top.aiolife.mcp.config;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationContext;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.context.request.async.DeferredResult;
import org.springframework.web.context.request.async.DeferredResultProcessingInterceptor;

/** 跟踪本实例的 MCP GET 监听，保留 SDK 自己的完成回调和会话生命周期。 */
@Slf4j
@Component
@RequiredArgsConstructor
class McpSseListeners implements DeferredResultProcessingInterceptor {

    private final ApplicationContext application;
    private final Set<DeferredResult<?>> listeners = ConcurrentHashMap.newKeySet();
    private volatile boolean stopping;

    @Override
    public <T> void preProcess(NativeWebRequest request, DeferredResult<T> result) {
        listeners.add(result);
        if (stopping) {
            result.setResult(null);
        }
    }

    @Override
    public <T> void afterCompletion(NativeWebRequest request, DeferredResult<T> result) {
        listeners.remove(result);
    }

    /** 切流只结束当前监听，回滚到本实例后仍可建立新连接。 */
    int drain() {
        int closed = 0;
        for (var listener : List.copyOf(listeners)) {
            try {
                // 与 MVC 的 SSE complete 一致，让异步请求正常完成并释放 Tomcat 计数。
                if (listener.setResult(null)) {
                    closed++;
                }
            } catch (IllegalStateException exception) {
                // 客户端断开与异步派发可能同时发生，其余监听仍需处理。
                log.warn("结束 MCP SSE 监听时请求状态已变化", exception);
            }
        }
        if (closed > 0) {
            log.info("已结束 {} 个 MCP SSE 监听", closed);
        }
        return closed;
    }

    /** 在 Web 服务器开始等待请求前兜底，同时覆盖停机期间才进入异步处理的 GET。 */
    @EventListener
    public void onShutdown(ContextClosedEvent event) {
        if (event.getApplicationContext() == application) {
            stopping = true;
            drain();
        }
    }
}
