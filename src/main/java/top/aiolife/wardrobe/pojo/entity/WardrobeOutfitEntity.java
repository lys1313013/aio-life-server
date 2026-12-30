package top.aiolife.wardrobe.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.mybatis.StringListJsonTypeHandler;
import top.aiolife.core.pojo.entity.BaseEntity;

@Getter
@Setter
@TableName(value = "wardrobe_outfit", autoResultMap = true)
public class WardrobeOutfitEntity extends BaseEntity {
    private Long userId;
    /** 搭配名称，未命名时为空。 */
    private String name;

    @TableField(typeHandler = StringListJsonTypeHandler.class)
    private List<String> scene;

    @TableField(typeHandler = StringListJsonTypeHandler.class)
    private List<String> season;

    private String displayMode;
    private Integer rating;
    private String remark;
    private Integer version;
}
