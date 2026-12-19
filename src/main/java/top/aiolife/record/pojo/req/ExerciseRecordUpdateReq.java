package top.aiolife.record.pojo.req;

import top.aiolife.core.web.UpdateFields;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.LocalDate;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

/** ExerciseRecordUpdateReq：仅包含接口允许写入的字段。 */
@Getter
@EqualsAndHashCode(callSuper = true)
@Setter
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ExerciseRecordUpdateReq extends UpdateFields {

    /**
     * 运动类型ID(关联user_dict_data.id)
     */
    @Positive(message = "运动类型ID必须为正数")
    @JsonSetter(nulls = Nulls.FAIL)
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

    public void setDescription(String value) { this.description = provided("description", value); }
}
