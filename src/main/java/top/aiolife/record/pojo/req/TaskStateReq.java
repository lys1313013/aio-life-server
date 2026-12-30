package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

/** 指定一个或多个目标状态。勾选步骤时同时传入步骤 ID 和目标值。 */
@Data
public class TaskStateReq {
    @NotNull
    @Min(0)
    private Integer version;

    @Min(0)
    @Max(2)
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer status;

    @Min(0)
    @Max(1)
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer isStarred;

    @Positive
    @JsonSetter(nulls = Nulls.FAIL)
    private Long stepId;

    @Min(0)
    @Max(1)
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer isCompleted;
}
