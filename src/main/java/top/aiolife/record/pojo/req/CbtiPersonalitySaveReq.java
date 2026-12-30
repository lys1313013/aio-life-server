package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import top.aiolife.core.web.UpdateFields;

/**
 * CBTI 人格保存请求体
 *
 * @author Ethan
 * @date 2026/04/19
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class CbtiPersonalitySaveReq extends UpdateFields {

    @JsonSetter(nulls = Nulls.FAIL)
    private String code;

    @NotBlank(message = "name 不能为空")
    private String name;

    private String motto;

    private String color;

    @NotNull(message = "vector 不能为空")
    @Size(min = 15, max = 15, message = "vector 必须为长度15的数组")
    private List<@NotNull Integer> vector;

    private String description;

    private List<String> strengths;

    private List<String> weaknesses;

    private String techStack;

    private String spirit;

    @JsonSetter(nulls = Nulls.FAIL)
    private Boolean isSpecial;

    public void setMotto(String value) {
        this.motto = provided("motto", value);
    }

    public void setColor(String value) {
        this.color = provided("color", value);
    }

    public void setDescription(String value) {
        this.description = provided("description", value);
    }

    public void setStrengths(List<String> value) {
        this.strengths = provided("strengths", value);
    }

    public void setWeaknesses(List<String> value) {
        this.weaknesses = provided("weaknesses", value);
    }

    public void setTechStack(String value) {
        this.techStack = provided("techStack", value);
    }

    public void setSpirit(String value) {
        this.spirit = provided("spirit", value);
    }
}
