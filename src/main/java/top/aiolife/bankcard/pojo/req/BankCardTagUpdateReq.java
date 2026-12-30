package top.aiolife.bankcard.pojo.req;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.web.UpdateFields;

/** 局部修改银行卡标签，显式 null 清除颜色。 */
@Getter
@EqualsAndHashCode(callSuper = true)
@Setter
public class BankCardTagUpdateReq extends UpdateFields {
    @JsonSetter(nulls = Nulls.FAIL)
    @Size(max = 20)
    private String name;

    @Pattern(regexp = "#[0-9a-fA-F]{6}")
    private String color;

    @JsonSetter(nulls = Nulls.FAIL)
    @Min(0)
    @Max(1)
    private Integer isEnabled;

    public void setColor(String value) {
        color = provided("color", value);
    }
}
