package top.aiolife.sso.interceptor;

import cn.dev33.satoken.context.SaHolder;
import cn.dev33.satoken.stp.StpUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import top.aiolife.record.enums.AttachmentBizType;
import top.aiolife.sso.extension.BrowserExtensionSessionService;

@Component
@RequiredArgsConstructor
public class BrowserExtensionAuthInterceptor implements HandlerInterceptor {
    private static final String AUTHENTICATED = BrowserExtensionAuthInterceptor.class.getName();
    private static final String PREFIX = "Bearer " + BrowserExtensionSessionService.ACCESS_PREFIX;
    private static final Set<String> ALLOWED = Set.of(
            "GET /capture/options",
            "POST /capture/douban/preview",
            "POST /capture/douban/commit",
            "POST /capture/douban/sync",
            "POST /capture/purchase/preview",
            "POST /capture/purchase/commit",
            "GET /b-video/by-bvid",
            "POST /b-video/tagVideo",
            "POST /b-video/syncProgress",
            "DELETE /b-video/{id}",
            "POST /file/upload",
            "GET /device/{id}",
            "PUT /device/{id}",
            "GET /wardrobe/categories",
            "GET /wardrobe/items/{id}",
            "PUT /wardrobe/items/{id}",
            "GET /household/items/{id}",
            "PUT /household/items/{id}");

    private static final Set<String> UPLOAD_TYPES = Set.of(
            AttachmentBizType.READ_RECORD.getBizType(),
            AttachmentBizType.MOVIE.getBizType(),
            AttachmentBizType.DEVICE.getBizType(),
            AttachmentBizType.WARDROBE_ITEM.getBizType(),
            AttachmentBizType.HOUSEHOLD_ITEM.getBizType());

    private final BrowserExtensionSessionService sessions;

    public static boolean authenticated() {
        return Boolean.TRUE.equals(SaHolder.getStorage().get(AUTHENTICATED));
    }

    @Override
    public boolean preHandle(
            @NonNull HttpServletRequest request, @NonNull HttpServletResponse response, @NonNull Object handler) {
        String authorization = request.getHeader("Authorization");
        if (authorization == null || !authorization.startsWith(PREFIX)) {
            return true;
        }
        Object path = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        if (!ALLOWED.contains(request.getMethod() + " " + path)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "浏览器插件没有此接口权限");
        }
        if ("/file/upload".equals(path)) {
            String bizType = request.getParameter("bizType");
            if (bizType == null || !UPLOAD_TYPES.contains(bizType)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "浏览器插件没有此附件类型的上传权限");
            }
        }
        long userId = sessions.authenticate(authorization.substring("Bearer ".length()));
        StpUtil.switchTo(userId);
        SaHolder.getStorage().set(AUTHENTICATED, true);
        response.setHeader("Cache-Control", "no-store");
        return true;
    }

    @Override
    public void afterCompletion(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull Object handler,
            @Nullable Exception exception) {
        if (authenticated()) {
            SaHolder.getStorage().delete(AUTHENTICATED);
            StpUtil.endSwitch();
        }
    }
}
