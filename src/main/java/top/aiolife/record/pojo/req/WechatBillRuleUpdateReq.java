package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.Size;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.web.UpdateFields;

/** 局部更新规则。合并后至少保留一项匹配条件。 */
@Getter
@EqualsAndHashCode(callSuper = true)
@Setter
public class WechatBillRuleUpdateReq extends UpdateFields {
    @Size(max = 100)
    private String keyword;

    @Size(max = 100)
    private String goodsKeyword;

    @Size(max = 100)
    private String transactionTypeKeyword;

    @JsonSetter(nulls = Nulls.FAIL)
    private Long expenseTypeId;

    public void setKeyword(String value) {
        keyword = provided("keyword", value);
    }

    public void setGoodsKeyword(String value) {
        goodsKeyword = provided("goodsKeyword", value);
    }

    public void setTransactionTypeKeyword(String value) {
        transactionTypeKeyword = provided("transactionTypeKeyword", value);
    }
}
