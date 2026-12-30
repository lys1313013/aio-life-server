package top.aiolife.wardrobe.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.pojo.entity.BaseEntity;

@Getter
@Setter
@TableName("wardrobe_outfit_item")
public class WardrobeOutfitItemEntity extends BaseEntity {
    private Long userId;
    private Long outfitId;
    private Long itemId;
    private Integer sortOrder;
    /** JSONB 由服务端序列化已校验的排版属性。 */
    private String flatLayout;

    private String wearLayout;
}
