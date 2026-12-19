package top.aiolife.record.pojo.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 导入预览和管理页面共用的规则。 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class WechatBillRuleVO {
    private Long id;
    private String keyword;
    private String goodsKeyword;
    private String transactionTypeKeyword;
    private Long expenseTypeId;
}
