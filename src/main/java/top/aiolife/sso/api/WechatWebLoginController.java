package top.aiolife.sso.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import top.aiolife.core.id.IdCodec;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.web.CurrentUserId;
import top.aiolife.sso.pojo.vo.UserLoginVO;
import top.aiolife.sso.service.AuthService;
import top.aiolife.sso.wechat.WechatWebLoginService;

/**
 * 微信网页扫码登录控制器。
 *
 * @author Lys
 * @date 2026/11/13
 */
@Tag(name = "微信网页登录")
@RestController
@RequestMapping("/auth/wechat/web")
@RequiredArgsConstructor
public class WechatWebLoginController {
    public static final List<String> PUBLIC_PATHS = List.of(
            "/auth/wechat/web/capabilities",
            "/auth/wechat/web/create",
            "/auth/wechat/web/status",
            "/auth/wechat/web/exchange",
            "/auth/wechat/web/revoke");
    private final WechatWebLoginService service;

    @ModelAttribute
    public void noStore(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
    }

    @Operation(summary = "查询微信网页登录能力")
    @GetMapping("/capabilities")
    public ApiResponse<Map<String, Boolean>> capabilities() {
        return ApiResponse.success(Map.of("enabled", service.available()));
    }

    @Operation(summary = "创建微信网页登录二维码")
    @PostMapping("/create")
    public ApiResponse<WechatWebLoginService.Challenge> create(HttpServletRequest request) {
        return ApiResponse.success(service.create(request.getRemoteAddr()));
    }

    @Operation(summary = "创建微信绑定邮箱二维码")
    @PostMapping("/email-challenges")
    public ApiResponse<WechatWebLoginService.Challenge> createEmailChallenge(
            @CurrentUserId String userId, HttpServletRequest request) {
        AuthService.requireAccountSession();
        return ApiResponse.success(service.createEmailChallenge(IdCodec.decode(userId), request.getRemoteAddr()));
    }

    @Operation(summary = "创建微信首次设密二维码")
    @PostMapping("/password-challenges")
    public ApiResponse<WechatWebLoginService.Challenge> createPasswordChallenge(
            @CurrentUserId String userId, HttpServletRequest request) {
        AuthService.requireAccountSession();
        return ApiResponse.success(service.createPasswordChallenge(IdCodec.decode(userId), request.getRemoteAddr()));
    }

    @Operation(summary = "通过微信扫码首次设置登录密码")
    @PostMapping("/password")
    public ApiResponse<Void> initializePassword(
            @CurrentUserId String userId, @Valid @RequestBody PasswordRequest body, HttpServletRequest request) {
        AuthService.requireAccountSession();
        service.initializePassword(
                IdCodec.decode(userId),
                body.scene(),
                body.browserSecret(),
                body.newPassword(),
                request.getRemoteAddr());
        return ApiResponse.success();
    }

    @Operation(summary = "查询微信网页扫码状态")
    @PostMapping("/status")
    public ApiResponse<Map<String, String>> status(@Valid @RequestBody BrowserRequest body) {
        return state(service.status(body.scene(), body.browserSecret()));
    }

    @Operation(summary = "兑换微信网页登录凭据")
    @PostMapping("/exchange")
    public ApiResponse<UserLoginVO> exchange(@Valid @RequestBody BrowserRequest body, HttpServletRequest request) {
        return ApiResponse.success(service.exchange(body.scene(), body.browserSecret(), request.getRemoteAddr()));
    }

    @Operation(summary = "撤销微信网页登录二维码")
    @PostMapping("/revoke")
    public ApiResponse<Void> revoke(@Valid @RequestBody BrowserRequest body) {
        service.revoke(body.scene(), body.browserSecret());
        return ApiResponse.success();
    }

    @Operation(summary = "扫描微信网页二维码")
    @PostMapping("/scan")
    public ApiResponse<WechatWebLoginService.ScanResult> scan(
            @CurrentUserId String userId, @Valid @RequestBody ScanRequest body) {
        AuthService.requireAccountSession();
        return ApiResponse.success(service.scan(body.scene(), IdCodec.decode(userId)));
    }

    @Operation(summary = "确认微信网页操作")
    @PostMapping("/confirm")
    public ApiResponse<Map<String, String>> confirm(
            @CurrentUserId String userId, @Valid @RequestBody ConfirmRequest body, HttpServletRequest request) {
        AuthService.requireAccountSession();
        return state(service.confirm(
                body.scene(), IdCodec.decode(userId), body.purpose(), body.loginCode(), request.getRemoteAddr()));
    }

    @Operation(summary = "拒绝微信网页操作")
    @PostMapping("/cancel")
    public ApiResponse<Map<String, String>> cancel(@CurrentUserId String userId, @Valid @RequestBody ScanRequest body) {
        AuthService.requireAccountSession();
        return state(service.cancel(body.scene(), IdCodec.decode(userId)));
    }

    private ApiResponse<Map<String, String>> state(String value) {
        return ApiResponse.success(Map.of("status", value));
    }

    public record BrowserRequest(
            @NotBlank @Pattern(regexp = "[a-f0-9]{32}") String scene,
            @NotBlank @Pattern(regexp = "[a-f0-9]{64}") String browserSecret) {}

    public record PasswordRequest(
            @NotBlank @Pattern(regexp = "[a-f0-9]{32}") String scene,
            @NotBlank @Pattern(regexp = "[a-f0-9]{64}") String browserSecret,
            @NotBlank @Size(min = 8, max = 128) String newPassword) {}

    public record ScanRequest(
            @NotBlank @Pattern(regexp = "[a-f0-9]{32}") String scene) {}

    public record ConfirmRequest(
            @NotBlank @Pattern(regexp = "[a-f0-9]{32}") String scene,

            @NotBlank @Pattern(regexp = "LOGIN|PASSWORD|EMAIL|CHANGE_EMAIL")
            String purpose,

            @NotBlank @Size(max = 256) String loginCode) {}
}
