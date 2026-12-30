package top.aiolife.record.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import top.aiolife.core.id.IdCodec;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.web.CurrentUserId;
import top.aiolife.record.convertor.RecordApiConvertor;
import top.aiolife.record.pojo.entity.UserThirdPartyAccountEntity;
import top.aiolife.record.pojo.req.UserThirdPartyAccountCreateReq;
import top.aiolife.record.pojo.req.UserThirdPartyAccountEnabledReq;
import top.aiolife.record.pojo.req.UserThirdPartyAccountUpdateReq;
import top.aiolife.record.pojo.req.UserThirdPartyAccountVerifyReq;
import top.aiolife.record.pojo.vo.UserThirdPartyAccountVO;
import top.aiolife.record.pojo.vo.UserThirdPartyAccountVerifyVO;
import top.aiolife.record.service.IUserThirdPartyAccountService;

/**
 * 用户第三方账号绑定接口
 */
@Tag(name = "第三方账号绑定")
@RestController
@RequiredArgsConstructor
@RequestMapping("/userbinds")
public class UserThirdPartyAccountController {

    private final IUserThirdPartyAccountService userThirdPartyAccountService;

    /**
     * 获取当前用户的绑定列表
     */
    @Operation(summary = "查询第三方账号绑定", description = "默认仅返回启用项，账号绑定管理传 includeDisabled=true")
    @GetMapping("/list")
    public ApiResponse<List<UserThirdPartyAccountVO>> list(
            @CurrentUserId String userId, @RequestParam(defaultValue = "false") boolean includeDisabled) {
        List<UserThirdPartyAccountEntity> list =
                userThirdPartyAccountService.listForUser(IdCodec.decode(userId), includeDisabled);
        return ApiResponse.success(RecordApiConvertor.INSTANCE.toUserThirdPartyAccountVOList(list));
    }

    @Operation(summary = "验证第三方账号绑定", description = "查询表单里的账号或凭证是否可用，不保存绑定")
    @PostMapping("/verify")
    public ApiResponse<UserThirdPartyAccountVerifyVO> verify(
            @CurrentUserId String userId, @Valid @RequestBody UserThirdPartyAccountVerifyReq request) {
        return ApiResponse.success(userThirdPartyAccountService.verifyForUser(IdCodec.decode(userId), request));
    }

    /**
     * 新增绑定
     */
    @Operation(summary = "新增第三方账号绑定")
    @PostMapping
    public ApiResponse<Boolean> add(
            @CurrentUserId String userId,
            @Valid @RequestBody UserThirdPartyAccountCreateReq userThirdPartyAccountEntityReq) {
        UserThirdPartyAccountEntity userThirdPartyAccountEntity =
                RecordApiConvertor.INSTANCE.fromUserThirdPartyAccountCreateReq(userThirdPartyAccountEntityReq);
        return ApiResponse.success(
                userThirdPartyAccountService.createForUser(IdCodec.decode(userId), userThirdPartyAccountEntity));
    }

    /**
     * 更新绑定
     */
    @Operation(summary = "更新第三方账号绑定")
    @PutMapping
    public ApiResponse<Boolean> update(
            @CurrentUserId String userId,
            @Valid @RequestBody UserThirdPartyAccountUpdateReq userThirdPartyAccountEntityReq) {
        UserThirdPartyAccountEntity userThirdPartyAccountEntity =
                RecordApiConvertor.INSTANCE.fromUserThirdPartyAccountUpdateReq(userThirdPartyAccountEntityReq);
        return ApiResponse.success(userThirdPartyAccountService.updateForUser(
                IdCodec.decode(userId), userThirdPartyAccountEntity, userThirdPartyAccountEntityReq));
    }

    @Operation(summary = "启用或停用第三方账号绑定", description = "保留账号、凭证和同步记录")
    @PutMapping("/{id}/enabled")
    public ApiResponse<Boolean> setEnabled(
            @CurrentUserId String userId,
            @PathVariable String id,
            @Valid @RequestBody UserThirdPartyAccountEnabledReq request) {
        return ApiResponse.success(userThirdPartyAccountService.setEnabledForUser(
                IdCodec.decode(userId), IdCodec.decode(id), request.getEnabled()));
    }

    /**
     * 删除绑定
     */
    @Operation(summary = "删除第三方账号绑定")
    @DeleteMapping("/{id}")
    public ApiResponse<Boolean> delete(@CurrentUserId String userId, @PathVariable String id) {
        return ApiResponse.success(
                userThirdPartyAccountService.deleteForUser(IdCodec.decode(userId), IdCodec.decode(id)));
    }
}
