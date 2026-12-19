package top.aiolife.wardrobe.pojo.req;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;
import top.aiolife.core.web.UpdateFields;

/**
 * 分类请求 DTO
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class WardrobeCategorySaveReq extends UpdateFields {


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
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer sortOrder;

    public void setParentId(Long parentId) {
        this.parentId = provided("parentId", parentId);
    }

    public void setIcon(String icon) {
        this.icon = provided("icon", icon);
    }
}
