package top.aiolife.docs.mcp;

import cn.dev33.satoken.stp.StpUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.Ordered;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.support.DefaultMultipartHttpServletRequest;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.mcp.auth.McpSaTokenScope;
import top.aiolife.record.notification.HomeCardReminderService;
import top.aiolife.record.service.FilePreviewGuard;
import top.aiolife.record.service.IAttachmentService;
import top.aiolife.sso.interceptor.UserLastActiveInterceptor;
import top.aiolife.sso.service.SecondaryLockGuard;
import top.aiolife.sso.service.SecondaryLockPolicy;
import top.aiolife.sso.util.SecondaryLockSession;

/** 在独立 MVC 请求中执行已登记的操作，不发网络请求，不接受任何外部地址或身份字段。 */
@Component
@ConditionalOnProperty(name = "springdoc.api-docs.enabled", matchIfMissing = true)
final class ApiDispatcher implements WebMvcConfigurer {
    private static final String TARGET = ApiDispatcher.class.getName() + ".target";
    private final ObjectProvider<DispatcherServlet> servlet;
    private final ObjectProvider<SecondaryLockGuard> guards;
    private final ObjectProvider<IAttachmentService> attachments;
    private final ObjectProvider<FilePreviewGuard> fileGuards;
    private final ObjectProvider<HomeCardReminderService> homeCards;
    private final JsonMapper json = JsonMapper.builder().build();

    ApiDispatcher(
            ObjectProvider<DispatcherServlet> servlet,
            ObjectProvider<SecondaryLockGuard> guards,
            ObjectProvider<IAttachmentService> attachments,
            ObjectProvider<FilePreviewGuard> fileGuards,
            ObjectProvider<HomeCardReminderService> homeCards) {
        this.servlet = servlet;
        this.guards = guards;
        this.attachments = attachments;
        this.fileGuards = fileGuards;
        this.homeCards = homeCards;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
                    @Override
                    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                        if (!(request.getAttribute(TARGET) instanceof ApiOperationRegistry.Route route)) {
                            return true;
                        }
                        // 模板变量可能恰好是另一条静态路由。必须验证 MVC 最终匹配的方法和模板。
                        if (!(handler instanceof HandlerMethod target)
                                || !target.getMethod().equals(route.handler().getMethod())
                                || !target.getBeanType().equals(route.handler().getBeanType())
                                || !route.pattern()
                                        .equals(request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE))) {
                            response.setStatus(400);
                            return false;
                        }
                        return true;
                    }
                })
                .order(Ordered.HIGHEST_PRECEDENCE);
    }

    Object invoke(ApiOperationRegistry.Operation operation, HttpServletRequest source, ApiTools.Call input)
            throws Exception {
        var detail = operation.detail();
        var route = operation.route();
        var parameters = new ApiParameters(detail);
        String path = parameters.expand(detail.path(), input.path());
        var query = parameters.query(input.query());
        parameters.checkBody(input.body());
        if (route.upload() != (input.file() != null)) {
            throw new IllegalArgumentException("文件参数与接口不匹配");
        }
        if (route.admin()) {
            StpUtil.checkRole("admin");
        }
        var guard = guards.getObject();
        guard.checkRequest(path);
        checkRelatedMenus(guard, path, input);
        byte[] bytes = input.body() == null ? new byte[0] : json.writeValueAsBytes(input.body());
        var request = new ApiRequest(source, detail.method(), path, query, bytes, route.upload());
        request.setAttribute(TARGET, route);
        request.setAttribute(UserLastActiveInterceptor.INTERNAL_DISPATCH, true);
        HttpServletRequest target = request;
        if (route.upload()) {
            var files = new LinkedMultiValueMap<String, MultipartFile>();
            files.add("file", ApiUpload.decode(input.file()));
            target = new DefaultMultipartHttpServletRequest(request, files, Map.of(), Map.of());
        }
        // 原 REST 配置供客户端管理全部卡片。MCP 只展示当前可见项，仍由 MVC 生成配置和校验权限。
        if (path.equals("/dashboard/tasks")) {
            var types = homeCards.getObject().visibleTypes(StpUtil.getLoginIdAsLong());
            var cards = (JsonNode) dispatch(target, false);
            var byType = new HashMap<String, JsonNode>();
            for (var card : cards) {
                byType.put(card.path("type").asString(), card);
            }
            return types.stream().map(byType::get).filter(Objects::nonNull).toList();
        }
        return dispatch(target, route.binary());
    }

    private void checkRelatedMenus(SecondaryLockGuard guard, String path, ApiTools.Call input) {
        long user = StpUtil.getLoginIdAsLong();
        var related = SecondaryLockPolicy.relatedApiMenus(path);
        if (!related.isEmpty()) {
            guard.checkMenus(user, related.toArray(String[]::new));
        }
        if (path.startsWith("/dashboard/card/")
                && !homeCards.getObject().isVisible(user, (String) input.path().get("type"))) {
            throw new IllegalArgumentException("首页卡片未开启或不可用");
        }
        if (!path.startsWith("/file/")) {
            return;
        }
        String type;
        if (path.equals("/file/upload")) {
            type = (String) input.query().get("bizType");
        } else {
            var attachment =
                    attachments.getObject().getByKey((String) input.path().get("id"));
            // 先核验归属，再根据文件类型返回菜单锁提示，避免暴露其他用户的附件信息。
            var access = fileGuards.getObject();
            if (attachment == null
                    || access.check(attachment, access.resolveIdentity()) != FilePreviewGuard.AccessDecision.ALLOW) {
                throw new IllegalArgumentException("文件不可用");
            }
            type = attachment.getBizType();
        }
        String menu = SecondaryLockPolicy.attachmentMenu(type);
        if (menu != null) {
            guard.checkMenus(user, menu);
        }
    }

    private Object dispatch(HttpServletRequest target, boolean binary) throws Exception {
        var response = new ApiResponseBuffer(binary);
        // REST 调试入口也必须隔离 SaStorage。API Key 只继承当前用户，绝不附加解锁会话。
        McpSaTokenScope.runWithContext(StpUtil.getLoginIdAsLong(), SecondaryLockSession.currentHash(), null, () -> {
            servlet.getObject().service(target, response);
            return null;
        });
        byte[] content = response.content();
        int status = response.getStatus();
        if (status < 200 || status >= 300) {
            throw new IllegalArgumentException("业务接口返回 HTTP " + status);
        }
        String type = response.getContentType();
        if (binary && type != null && !MediaType.APPLICATION_JSON.isCompatibleWith(MediaType.parseMediaType(type))) {
            return Map.of("contentType", type, "base64", Base64.getEncoder().encodeToString(content));
        }
        JsonNode result = json.readTree(content);
        if (result == null
                || !result.path("code").isIntegralNumber()
                || !result.path("code").canConvertToInt()) {
            throw new IllegalStateException("未收到有效业务响应。写入结果请先核对，勿重复提交");
        }
        if (result.path("code").asInt() != 0) {
            throw new IllegalArgumentException(result.toString());
        }
        return result.path("data");
    }
}
