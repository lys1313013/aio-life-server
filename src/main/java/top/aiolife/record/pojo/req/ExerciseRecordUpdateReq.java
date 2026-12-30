package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.web.UpdateFields;

/** ExerciseRecordUpdateReq：仅包含接口允许写入的字段。 */
@Getter
@EqualsAndHashCode(callSuper = true)
@Setter
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ExerciseRecordUpdateReq extends UpdateFields {

    /**
     * 二级运动类型 ID，不能传一级分组 ID
     */
    @Positive(message = "运动类型ID必须为正数")
    @JsonSetter(nulls = Nulls.FAIL)
    @Schema(description = "已启用的二级运动类型 ID，不能传一级分组 ID")
    private Long exerciseTypeId;

    /**
     * 运动日期
     */
    @JsonFormat(pattern = "yyyy-MM-dd")
    @JsonSetter(nulls = Nulls.FAIL)
    private LocalDate exerciseDate;

    /**
     * 运动次数
     */
    @PositiveOrZero(message = "运动数量不能为负数")
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer exerciseCount;

    /**
     * 运动描述
     */
    private String description;

    public void setDescription(String value) {
        this.description = provided("description", value);
    }
}
