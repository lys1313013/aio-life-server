package top.aiolife.record.pojo.vo;

import java.util.List;
import lombok.Getter;
import lombok.Setter;
import tools.jackson.databind.annotation.JsonSerialize;
import top.aiolife.core.json.CountSerializer;

/** 同一筛选范围的总笔数、金额及当前页明细。 */
@Getter
@Setter
public class ExpensePageVO {
    @JsonSerialize(using = CountSerializer.class)
    private Long total;
    /** 十进制金额保留两位小数，跨端展示不经过浮点转换。 */
    private String totalAmount;

    private List<ExpenseVO> items;
}
