package top.aiolife.tag.pojo.req;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Data;

@Data
public class UserTagCreateReq {
    @NotBlank
    @Size(max = 50)
    private String name;

    @Pattern(regexp = "#[0-9a-fA-F]{6}")
    private String color;

    @Size(max = 100)
    private String icon;

    @NotBlank
    private String scope;

    @NotNull
    private List<String> bizTypes;

    @Size(max = 500)
    private String remark;

    @Min(0)
    @Max(1)
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer isEnabled = 1;
}
