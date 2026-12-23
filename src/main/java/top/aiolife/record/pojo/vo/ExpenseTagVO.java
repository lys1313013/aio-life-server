package top.aiolife.record.pojo.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ExpenseTagVO {
    private Long id;
    private String name;
    private String color;
    private String icon;
    private Integer isEnabled;
}
