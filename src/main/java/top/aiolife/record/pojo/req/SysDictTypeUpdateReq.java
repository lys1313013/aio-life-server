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

/** SysDictTypeUpdateReq：仅包含接口允许写入的字段。 */
@Data
@EqualsAndHashCode(callSuper = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class SysDictTypeUpdateReq extends UpdateFields {

    /**
     * 字典名称
     */
    private String dictName;

    /**
     * 字典类型
     */
    @Pattern(regexp = "(?s).*\\S.*", message = "字典类型不能是空白")
    @JsonSetter(nulls = Nulls.FAIL)
    private String dictType;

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

    public void setDictName(String dictName) {
        this.dictName = provided("dictName", dictName);
    }

    public void setRemark(String remark) {
        this.remark = provided("remark", remark);
    }
}
