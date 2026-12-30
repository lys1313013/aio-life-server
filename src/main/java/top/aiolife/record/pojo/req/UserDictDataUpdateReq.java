package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Data;
import lombok.EqualsAndHashCode;
import top.aiolife.core.web.UpdateFields;

/** UserDictDataUpdateReq：仅包含接口允许写入的字段。 */
@Data
@EqualsAndHashCode(callSuper = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class UserDictDataUpdateReq extends UpdateFields {

    @NotNull
    private Long id;

    /** 上级分类 ID，一级分类为空。 */
    private Long parentId;

    /**
     * 模板ID，指向被覆盖的公共字典ID
     */
    private Long templateId;

    /**
     * 字典类型
     */
    @Pattern(regexp = "(?s).*\\S.*", message = "字典类型不能是空白")
    @JsonSetter(nulls = Nulls.FAIL)
    private String dictType;

    /**
     * 字典排序
     */
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer sortOrder;

    /**
     * 字典标签(分类名称)
     */
    @Pattern(regexp = "(?s).*\\S.*", message = "字典标签不能是空白")
    private String dictLabel;

    /**
     * 字典键值(分类标识)
     */
    private String dictValue;

    /**
     * 颜色值(Hex)
     */
    private String color;

    /**
     * 图标名称(Iconify格式)
     */
    private String icon;

    /**
     * 字典项的补充属性（JSON 字符串）
     */
    private String extraData;

    /**
     * 是否默认值：1=是，0=否
     */
    @Min(0)
    @Max(1)
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer isDefault;

    /**
     * 是否启用：1=启用，0=停用
     */
    @Min(0)
    @Max(1)
    private Integer isEnabled;

    /**
     * 是否只读：1=是，0=否；用于限制普通用户修改公共分类
     */
    @Min(0)
    @Max(1)
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer isReadonly;

    /**
     * 备注
     */
    private String remark;

    public void setParentId(Long parentId) {
        this.parentId = provided("parentId", parentId);
    }

    public void setDictLabel(String dictLabel) {
        this.dictLabel = provided("dictLabel", dictLabel);
    }

    public void setDictValue(String dictValue) {
        this.dictValue = provided("dictValue", dictValue);
    }

    public void setColor(String color) {
        this.color = provided("color", color);
    }

    public void setIcon(String icon) {
        this.icon = provided("icon", icon);
    }

    public void setExtraData(String extraData) {
        this.extraData = provided("extraData", extraData);
    }

    public void setIsEnabled(Integer isEnabled) {
        this.isEnabled = provided("isEnabled", isEnabled);
    }

    public void setRemark(String remark) {
        this.remark = provided("remark", remark);
    }
}
