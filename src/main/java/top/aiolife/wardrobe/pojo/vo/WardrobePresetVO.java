package top.aiolife.wardrobe.pojo.vo;

import lombok.Data;

/** 公共分类管理使用平铺列表，单条写入结果可直接合并。 */
@Data
public class WardrobePresetVO {
    private Long id;
    private String name;
    private String icon;
    private Long parentId;
    private Integer sortOrder;
}
