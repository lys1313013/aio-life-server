package top.aiolife.wardrobe.pojo.req;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 分类请求 DTO
 */
@Data
public class WardrobeCategorySaveReq {


    /**
     * 分类名称
     */
    @NotBlank(message = "请输入分类名称")
    @Size(max = 50, message = "分类名称不能超过50个字符")
    private String name;

    /**
     * 图标
     */
    @Size(max = 50, message = "分类图标不能超过50个字符")
    private String icon;

    /**
     * 父分类ID
     */
    private Long parentId;

    /**
     * 排序
     */
    private Integer sortOrder;
}
