package top.aiolife.record.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.pojo.entity.BaseEntity;

/** 微信账单交易对方到公共支出类型的映射。 */
@Getter
@Setter
@TableName("wechat_bill_rule")
public class WechatBillRuleEntity extends BaseEntity {
    private String keyword;
    private String goodsKeyword;
    private String transactionTypeKeyword;
    private Long expenseTypeId;
}
