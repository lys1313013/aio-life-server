package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Data;

/** TimeRecordExerciseReq：接口专用字段。 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class TimeRecordExerciseReq {
    /** 已有运动记录 ID；新增明细不传。 */
    private String id;

    @NotNull(message = "运动类型不能为空")
    @Positive(message = "运动类型ID必须为正数")
    @Schema(description = "已启用的二级运动类型 ID，不能传一级分组 ID")
    private Long exerciseTypeId;

    @PositiveOrZero(message = "运动数量不能为负数")
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer exerciseCount;

    private String description;
}
