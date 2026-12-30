package top.aiolife.tag.pojo.req;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import top.aiolife.core.web.UpdateFields;

@Data
@EqualsAndHashCode(callSuper = true)
public class UserTagUpdateReq extends UpdateFields {
    @JsonSetter(nulls = Nulls.FAIL)
    @Size(max = 50)
    private String name;

    @Pattern(regexp = "#[0-9a-fA-F]{6}")
    private String color;

    @Size(max = 100)
    private String icon;

    @JsonSetter(nulls = Nulls.FAIL)
    private String scope;

    @JsonSetter(nulls = Nulls.FAIL)
    private List<String> bizTypes;

    @Size(max = 500)
    private String remark;

    @Min(0)
    @Max(1)
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer isEnabled;

    public void setColor(String value) {
        color = provided("color", value);
    }

    public void setIcon(String value) {
        icon = provided("icon", value);
    }

    public void setRemark(String value) {
        remark = provided("remark", value);
    }
}
