package top.aiolife.sso.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import top.aiolife.core.id.IdCodec;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.web.CurrentUserId;
import top.aiolife.sso.pojo.req.BindEmailReq;
import top.aiolife.sso.pojo.req.EmailBindingCodeReq;
import top.aiolife.sso.pojo.req.VerifyEmailChangeReq;
import top.aiolife.sso.service.AuthService;
import top.aiolife.sso.service.EmailBindingService;

/** 当前账号的邮箱绑定与换绑。 */
@Tag(name = "邮箱绑定")
@RestController
@RequestMapping("/auth/email-binding")
@RequiredArgsConstructor
public class EmailBindingController {
    private final EmailBindingService service;

    @Operation(summary = "向当前已绑定邮箱发送换绑身份验证码")
    @PostMapping("/current-code")
    public ApiResponse<Integer> sendCurrentCode(@CurrentUserId String userId, HttpServletRequest request) {
        AuthService.requireAccountSession();
        return ApiResponse.success(service.sendCurrentCode(IdCodec.decode(userId), request.getRemoteAddr()));
    }

    @Operation(summary = "通过原邮箱或本人微信验证换绑身份，返回短期凭证")
    @PostMapping("/verify")
    public ApiResponse<String> verify(@CurrentUserId String userId, @Valid @RequestBody VerifyEmailChangeReq body) {
        AuthService.requireAccountSession();
        return ApiResponse.success(service.verifyChange(IdCodec.decode(userId), body));
    }

    @Operation(summary = "发送绑定邮箱验证码", description = "返回再次发送需等待的秒数。")
    @PostMapping("/code")
    public ApiResponse<Integer> sendCode(@CurrentUserId String userId, @Valid @RequestBody EmailBindingCodeReq body,
                                         HttpServletRequest request) {
        AuthService.requireAccountSession();
        return ApiResponse.success(service.sendCode(IdCodec.decode(userId), body, request.getRemoteAddr()));
    }

    @Operation(summary = "确认绑定或换绑邮箱")
    @PostMapping
    public ApiResponse<Void> bind(@CurrentUserId String userId, @Valid @RequestBody BindEmailReq body) {
        AuthService.requireAccountSession();
        service.bind(IdCodec.decode(userId), body);
        return ApiResponse.success();
    }
}
