package top.aiolife.record.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.record.pojo.vo.WechatBillRuleVO;
import top.aiolife.record.service.WechatBillRuleService;

@Tag(name = "账单导入")
@RestController
@RequiredArgsConstructor
@RequestMapping("/bill-import")
public class WechatBillRuleController {
    private final WechatBillRuleService service;

    @Operation(summary = "查询微信账单导入规则", description = "交易对方、商品说明和交易类型同时包含已填关键词。按条件数降序、总长度降序、规则ID升序取首条可见规则。")
    @GetMapping("/wechat-rules")
    public ApiResponse<List<WechatBillRuleVO>> rules() {
        return ApiResponse.success(service.listRules(false));
    }
}
