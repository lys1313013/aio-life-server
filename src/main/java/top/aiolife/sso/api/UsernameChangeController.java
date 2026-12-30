package top.aiolife.sso.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import top.aiolife.core.id.IdCodec;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.web.CurrentUserId;
import top.aiolife.sso.pojo.req.ChangeUsernameReq;
import top.aiolife.sso.pojo.vo.UsernameChangeVO;
import top.aiolife.sso.service.AuthService;
import top.aiolife.sso.service.UsernameChangeService;

@Tag(name = "登录账号")
@RestController
@RequestMapping("/auth/username")
@RequiredArgsConstructor
public class UsernameChangeController {
    private final UsernameChangeService service;

    @Operation(summary = "查询本人登录账号与年度剩余修改次数")
    @GetMapping
    public ApiResponse<UsernameChangeVO> status(@CurrentUserId String userId) {
        AuthService.requireAccountSession();
        return ApiResponse.success(service.status(IdCodec.decode(userId)));
    }

    @Operation(summary = "修改本人登录账号，每个北京时间自然年最多两次")
    @PutMapping
    public ApiResponse<UsernameChangeVO> change(
            @CurrentUserId String userId, @Valid @RequestBody ChangeUsernameReq body) {
        AuthService.requireAccountSession();
        return ApiResponse.success(service.change(IdCodec.decode(userId), body));
    }
}
