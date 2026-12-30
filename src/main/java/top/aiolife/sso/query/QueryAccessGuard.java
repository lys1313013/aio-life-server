package top.aiolife.sso.query;

import cn.dev33.satoken.context.SaHolder;
import cn.dev33.satoken.stp.StpUtil;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** 查询授权只能由原登录会话管理；内部凭据检查也接受已通过拦截器的 API Key。 */
@Component
final class QueryAccessGuard {
    private static final String BEARER = "Bearer ";

    String requireSessionToken(HttpServletRequest request) {
        return requireBearer(request, false).token();
    }

    Credential requireQueryCredential(HttpServletRequest request) {
        return requireBearer(request, true);
    }

    private Credential requireBearer(HttpServletRequest request, boolean allowApiKey) {
        boolean apiKey = Boolean.TRUE.equals(SaHolder.getStorage().get("IS_API_KEY_AUTH"));
        String header = request.getHeader("Authorization");
        String token = header != null && header.startsWith(BEARER) ? header.substring(BEARER.length()) : "";
        if (token.isEmpty()
                || (apiKey && !allowApiKey)
                || (!apiKey && (StpUtil.isSwitch() || !token.equals(StpUtil.getTokenValue())))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, allowApiKey ? "需要显式 Bearer 凭据" : "请使用登录会话管理查询授权");
        }
        return new Credential(token, apiKey);
    }

    record Credential(String token, boolean apiKey) {
        @Override
        public String toString() {
            return "Credential[apiKey=" + apiKey + "]";
        }
    }
}
