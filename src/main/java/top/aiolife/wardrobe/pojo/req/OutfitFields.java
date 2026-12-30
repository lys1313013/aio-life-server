package top.aiolife.wardrobe.pojo.req;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import top.aiolife.core.web.UpdateFields;

/** 搭配元数据。可清空字段由 setter 记录是否出现。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class OutfitFields extends UpdateFields {
    @Size(max = 100)
    private String name;

    private List<@NotNull @Size(max = 50) String> scene;

    @Size(max = 4)
    private List<@NotNull @Pattern(regexp = "春|夏|秋|冬") String> season;

    @Pattern(regexp = "WEAR|FLAT")
    @JsonSetter(nulls = Nulls.FAIL)
    private String displayMode;

    @Min(0)
    @Max(5)
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer rating;

    @Size(max = 500)
    private String remark;

    public void setName(String name) {
        this.name = provided("name", name);
    }

    public void setScene(List<String> scene) {
        this.scene = provided("scene", scene);
    }

    public void setSeason(List<String> season) {
        this.season = provided("season", season);
    }

    public void setRemark(String remark) {
        this.remark = provided("remark", remark);
    }
}
