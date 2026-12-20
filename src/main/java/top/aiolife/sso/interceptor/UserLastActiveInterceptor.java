package top.aiolife.sso.interceptor;

import cn.dev33.satoken.context.SaHolder;
import cn.dev33.satoken.stp.StpUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.jspecify.annotations.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import top.aiolife.sso.service.UserLastActiveStore;

/**
 * 记录用户最后活跃时间（Token 请求）：写 Redis，低频同步到 DB
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class UserLastActiveInterceptor implements HandlerInterceptor {

    /** 内部 MVC 分派的访问由外层请求统一记账。 */
    public static final String INTERNAL_DISPATCH = UserLastActiveInterceptor.class.getName() + ".internalDispatch";

    private final UserLastActiveStore active;

    /**
     * 同一用户更新活跃时间的最小间隔（秒），避免过于频繁写 Redis / dirty set
     */
    @Value("${spring.user.last-active.threshold-seconds:60}")
    private long thresholdSeconds;

    @Override
    public void afterCompletion(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull Object handler,
            Exception ex
    ) {
        try {
            // API Key 不计入。MCP 内部分派使用切换身份，真实登录请求仅在外层记录一次。
            if (Boolean.TRUE.equals(request.getAttribute(INTERNAL_DISPATCH))
                    || Boolean.TRUE.equals(SaHolder.getStorage().get("IS_API_KEY_AUTH"))) {
                return;
            }
            if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
                return;
            }
            if (!StpUtil.isLogin()) {
                return;
            }

            active.record(StpUtil.getLoginIdAsString(), System.currentTimeMillis(),
                    Math.max(0, thresholdSeconds) * 1000);
        } catch (Exception e) {
            // 记录活跃时间失败不应影响主流程
            log.debug("记录用户最后活跃时间失败", e);
        }
    }
}
