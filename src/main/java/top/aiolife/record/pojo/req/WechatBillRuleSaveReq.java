package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 微信账单公共分类规则。 */
@Data
public class WechatBillRuleSaveReq {
    @Size(max = 100, message = "关键词不能超过100个字符")
    private String keyword;

    @Size(max = 100, message = "商品说明关键词不能超过100个字符")
    private String goodsKeyword;

    @Size(max = 100, message = "交易类型关键词不能超过100个字符")
    private String transactionTypeKeyword;

    @JsonIgnore
    @AssertTrue(message = "请至少填写一个匹配条件")
    public boolean isConditionPresent() {
        return (keyword != null && !keyword.isBlank())
                || (goodsKeyword != null && !goodsKeyword.isBlank())
                || (transactionTypeKeyword != null && !transactionTypeKeyword.isBlank());
    }

    @NotNull(message = "请选择公共支出类型")
    private Long expenseTypeId;
}
