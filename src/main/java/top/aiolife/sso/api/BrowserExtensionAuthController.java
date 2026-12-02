package top.aiolife.sso.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.web.CurrentUserId;
import top.aiolife.sso.extension.BrowserExtensionSessionService;
import top.aiolife.sso.pojo.req.BrowserExtensionAuthorizeReq;
import top.aiolife.sso.pojo.req.BrowserExtensionExchangeReq;
import top.aiolife.sso.pojo.req.BrowserExtensionRefreshReq;
import top.aiolife.sso.pojo.vo.BrowserExtensionSessionVO;

@Tag(name = "浏览器插件授权")
@RestController
@RequestMapping("/auth/browser-extension")
@RequiredArgsConstructor
public class BrowserExtensionAuthController {
    public static final String[] PUBLIC_PATHS = {
            "/auth/browser-extension/exchange", "/auth/browser-extension/refresh", "/auth/browser-extension/revoke"
    };

    private final BrowserExtensionSessionService sessions;

    @ModelAttribute
    void noCaching(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
    }

    @Operation(summary = "签发浏览器插件一次性授权码")
    @PostMapping("/authorize")
    public ApiResponse<String> authorize(@CurrentUserId long userId,
                                         @RequestHeader("Authorization") String authorization,
                                         @Valid @RequestBody BrowserExtensionAuthorizeReq body) {
        return ApiResponse.success(sessions.authorize(userId, authorization, body.getCodeChallenge()));
    }

    @Operation(summary = "兑换浏览器插件会话")
    @PostMapping("/exchange")
    public ApiResponse<BrowserExtensionSessionVO> exchange(@Valid @RequestBody BrowserExtensionExchangeReq body) {
        return ApiResponse.success(sessions.exchange(body.getCode(), body.getCodeVerifier()));
    }

    @Operation(summary = "续期浏览器插件会话")
    @PostMapping("/refresh")
    public ApiResponse<BrowserExtensionSessionVO> refresh(@Valid @RequestBody BrowserExtensionRefreshReq body) {
        return ApiResponse.success(sessions.refresh(body.getRefreshToken()));
    }

    @Operation(summary = "撤销浏览器插件会话")
    @PostMapping("/revoke")
    public ApiResponse<Void> revoke(@Valid @RequestBody BrowserExtensionRefreshReq body) {
        sessions.revoke(body.getRefreshToken());
        return ApiResponse.success();
    }
}
