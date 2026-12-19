package top.aiolife.record.pojo.req;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

/** 指定一个或多个目标状态。勾选步骤时同时传入步骤 ID 和目标值。 */
@Data
public class TaskStateReq {
    @NotNull @Min(0)
    private Integer version;

    @Min(0) @Max(2)
    private Integer status;

    @Min(0) @Max(1)
    private Integer isStarred;

    @Positive
    private Long stepId;

    @Min(0) @Max(1)
    private Integer isCompleted;
}
