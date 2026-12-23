package top.aiolife.tag.pojo.vo;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class UserTagVO {
    private Long id;
    private String name;
    private String color;
    private String icon;
    private Integer isEnabled;
    private String scope;
    private List<String> bizTypes;
    private Integer sortOrder;
    private String remark;
}
