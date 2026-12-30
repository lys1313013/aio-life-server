package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import lombok.Data;
import lombok.EqualsAndHashCode;
import top.aiolife.core.web.UpdateFields;

/** SysDictDataUpdateReq：仅包含接口允许写入的字段。 */
@Data
@EqualsAndHashCode(callSuper = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class SysDictDataUpdateReq extends UpdateFields {

    /**
     * 所属字典类型ID
     */
    @JsonSetter(nulls = Nulls.FAIL)
    private Long dictTypeId;

    /**
     * 字典排序
     */
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer sortOrder;

    /**
     * 字典标签
     */
    @Pattern(regexp = "(?s).*\\S.*", message = "字典标签不能是空白")
    @JsonSetter(nulls = Nulls.FAIL)
    private String dictLabel;

    /**
     * 字典值
     */
    @Pattern(regexp = "(?s).*\\S.*", message = "字典值不能是空白")
    @JsonSetter(nulls = Nulls.FAIL)
    private String dictValue;

    /**
     * CSS类名
     */
    private String cssClass;

    /**
     * 列表类名
     */
    private String listClass;

    /**
     * 是否默认值：1=是，0=否
     */
    @Min(0)
    @Max(1)
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer isDefault;

    /**
     * 状态
     */
    @Min(0)
    @Max(1)
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer isEnabled;

    /**
     * 备注
     */
    private String remark;

    public void setCssClass(String cssClass) {
        this.cssClass = provided("cssClass", cssClass);
    }

    public void setListClass(String listClass) {
        this.listClass = provided("listClass", listClass);
    }

    public void setRemark(String remark) {
        this.remark = provided("remark", remark);
    }
}
