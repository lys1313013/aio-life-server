package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.NotNull;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.web.UpdateFields;

/** TimeTrackerCategoryUpdateReq：仅包含接口允许写入的字段。 */
@Getter
@EqualsAndHashCode(callSuper = true)
@Setter
@JsonInclude(JsonInclude.Include.NON_NULL)
public class TimeTrackerCategoryUpdateReq extends UpdateFields {

    @NotNull
    private Long id;

    /** 上级分类ID；null 表示根分类。 */
    private Long parentId;

    /** 覆盖记录是否继承公共分类的父级；仅编辑公共分类覆盖时有效。 */
    @JsonSetter(nulls = Nulls.FAIL)
    private Boolean inheritParent;

    /**
     * 分类名称
     */
    private String name;

    /**
     * 颜色值(Hex)
     */
    private String color;

    /**
     * 图标名称(Iconify格式)
     */
    private String icon;

    /**
     * 描述
     */
    private String description;

    /**
     * 是否记录时间
     */
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer isTrackTime;

    /**
     * 排序权重
     */
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer sortOrder;

    /**
     * 是否启用：1-启用，0-禁用
     */
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer isEnabled;

    /**
     * 模板ID，指向被覆盖的公共分类ID
     */
    private Long templateId;

    @JsonIgnore
    public boolean isParentIdSpecified() {
        return hasField("parentId");
    }

    public void setParentId(Long value) {
        this.parentId = provided("parentId", value);
    }

    public void setName(String value) {
        this.name = provided("name", value);
    }

    public void setColor(String value) {
        this.color = provided("color", value);
    }

    public void setIcon(String value) {
        this.icon = provided("icon", value);
    }

    public void setDescription(String value) {
        this.description = provided("description", value);
    }
}
