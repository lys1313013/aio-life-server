package top.aiolife.sso.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import top.aiolife.core.id.IdCodec;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.web.CurrentUserId;
import top.aiolife.sso.service.AuthService;
import top.aiolife.sso.wechat.WechatAuthRequests;
import top.aiolife.sso.wechat.WechatAuthService;
import top.aiolife.sso.wechat.WechatLoginVO;
import top.aiolife.sso.wechat.WechatMiniClient;

/**
 * 单个微信小程序的认证入口，App / Web 不使用这些凭证交换接口。
 *
 * @author Lys
 * @date 2026/11/13
 */
@Tag(name = "微信小程序登录")
@RestController
@RequestMapping("/auth/wechat/mini")
@RequiredArgsConstructor
public class WechatAuthController {
    public static final List<String> PUBLIC_PATHS =
            List.of("/auth/wechat/mini/capabilities", "/auth/wechat/mini/login", "/auth/wechat/mini/register");
    private final WechatAuthService service;
    private final WechatMiniClient client;

    /** 登录页按服务端配置展示入口，不暴露 AppSecret。 */
    @Operation(summary = "查询微信小程序登录能力")
    @GetMapping("/capabilities")
    public ApiResponse<Map<String, Boolean>> capabilities() {
        boolean enabled = client.enabled();
        return ApiResponse.success(Map.of("enabled", enabled, "registrationEnabled", enabled));
    }

    /** 校验 loginCode，已绑定则登录，否则返回五分钟临时票据。 */
    @Operation(summary = "微信小程序登录")
    @PostMapping("/login")
    public ApiResponse<WechatLoginVO> login(
            @Valid @RequestBody WechatAuthRequests.Login body, HttpServletRequest request) {
        return ApiResponse.success(service.login(body.loginCode(), request.getRemoteAddr()));
    }

    /** 用户明确选择注册后，仅使用已验证的微信身份创建账号，手机号可选。 */
    @Operation(summary = "通过微信小程序注册账号")
    @PostMapping("/register")
    public ApiResponse<WechatLoginVO> register(
            @Valid @RequestBody WechatAuthRequests.Register body, HttpServletRequest request) {
        return ApiResponse.success(service.register(body, request.getRemoteAddr()));
    }

    /** 使用当前业务会话及原账号密码，绑定已验证的微信身份。 */
    @Operation(summary = "绑定微信小程序身份")
    @PostMapping("/bind")
    public ApiResponse<WechatLoginVO> bind(
            @CurrentUserId String userId,
            @Valid @RequestBody WechatAuthRequests.Bind body,
            HttpServletRequest request) {
        AuthService.requireAccountSession();
        return ApiResponse.success(service.bind(IdCodec.decode(userId), body, request.getRemoteAddr()));
    }

    /** 无密码账号通过新鲜微信凭证首次设置密码，不能覆盖已有密码。 */
    @Operation(summary = "为微信账号首次设置登录密码")
    @PostMapping("/password")
    public ApiResponse<Void> initializePassword(
            @CurrentUserId String userId,
            @Valid @RequestBody WechatAuthRequests.InitializePassword body,
            HttpServletRequest request) {
        AuthService.requireAccountSession();
        service.initializePassword(IdCodec.decode(userId), body, request.getRemoteAddr());
        return ApiResponse.success();
    }
}
