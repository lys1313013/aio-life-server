package top.aiolife.tag.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.mybatis.StringListJsonTypeHandler;
import top.aiolife.core.pojo.entity.BaseEntity;

@Getter
@Setter
@TableName(value = "user_tag", autoResultMap = true)
public class UserTagEntity extends BaseEntity {
    private Long userId;
    private String name;
    private String color;
    private String icon;
    private String scope;

    @TableField(typeHandler = StringListJsonTypeHandler.class)
    private List<String> bizTypes;

    private Integer sortOrder;
    private Integer isEnabled;
    private String remark;
}
