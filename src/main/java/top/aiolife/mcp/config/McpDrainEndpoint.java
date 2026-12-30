package top.aiolife.mcp.config;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.actuate.endpoint.Access;
import org.springframework.boot.actuate.endpoint.annotation.WriteOperation;
import org.springframework.boot.actuate.endpoint.web.WebEndpointResponse;
import org.springframework.boot.actuate.endpoint.web.annotation.WebEndpoint;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.stereotype.Component;

/** 蓝绿发布专用。仅接受容器内直连管理端口的 IPv4 回环请求。 */
@Component
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@WebEndpoint(id = "mcpdrain", defaultAccess = Access.NONE)
@RequiredArgsConstructor
public class McpDrainEndpoint {

    private final McpSseListeners listeners;
    private final HttpServletRequest request;

    @WriteOperation
    public WebEndpointResponse<Integer> drain() {
        if (!"127.0.0.1".equals(request.getLocalAddr())
                || !"127.0.0.1".equals(request.getRemoteAddr())
                || request.getHeader("Origin") != null) {
            return new WebEndpointResponse<>(WebEndpointResponse.STATUS_NOT_FOUND);
        }
        return new WebEndpointResponse<>(listeners.drain(), WebEndpointResponse.STATUS_OK);
    }
}
