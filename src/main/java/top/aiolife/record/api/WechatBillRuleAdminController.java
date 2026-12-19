package top.aiolife.record.api;

import cn.dev33.satoken.annotation.SaCheckRole;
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
import org.springframework.web.bind.annotation.RestController;
import top.aiolife.core.id.IdCodec;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.web.CurrentUserId;
import top.aiolife.record.pojo.req.WechatBillRuleSaveReq;
import top.aiolife.record.pojo.req.WechatBillRuleUpdateReq;
import top.aiolife.record.pojo.vo.UserDictDataVO;
import top.aiolife.record.pojo.vo.WechatBillRuleVO;
import top.aiolife.record.service.WechatBillRuleService;

@Tag(name = "微信账单分类管理")
@SaCheckRole("admin")
@RestController
@RequiredArgsConstructor
@RequestMapping("/system/wechat-bill-rules")
public class WechatBillRuleAdminController {
    private final WechatBillRuleService service;

    @Operation(summary = "查询微信账单分类规则")
    @GetMapping
    public ApiResponse<List<WechatBillRuleVO>> list() {
        return ApiResponse.success(service.listRules(true));
    }

    @Operation(summary = "查询微信账单公共支出类型")
    @GetMapping("/expense-types")
    public ApiResponse<List<UserDictDataVO>> types() {
        return ApiResponse.success(service.publicTypes());
    }

    @Operation(summary = "新增微信账单分类规则")
    @PostMapping
    public ApiResponse<WechatBillRuleVO> create(@Valid @RequestBody WechatBillRuleSaveReq request,
                                                @CurrentUserId String userId) {
        return ApiResponse.success(service.save(null, request, IdCodec.decode(userId)));
    }

    @Operation(summary = "修改微信账单分类规则")
    @PutMapping("/{id}")
    public ApiResponse<WechatBillRuleVO> update(@PathVariable String id,
                                                @Valid @RequestBody WechatBillRuleUpdateReq request,
                                                @CurrentUserId String userId) {
        return ApiResponse.success(service.update(IdCodec.decode(id), request, IdCodec.decode(userId)));
    }

    @Operation(summary = "删除微信账单分类规则")
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable String id, @CurrentUserId String userId) {
        service.delete(IdCodec.decode(id), IdCodec.decode(userId));
        return ApiResponse.success();
    }
}
