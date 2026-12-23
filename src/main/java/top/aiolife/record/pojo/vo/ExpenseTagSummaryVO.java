package top.aiolife.record.pojo.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ExpenseTagSummaryVO {
    private Long tagId;
    private String name;
    private String color;
    private String icon;
    private Integer expenseCount;
    private String totalAmount;
}
