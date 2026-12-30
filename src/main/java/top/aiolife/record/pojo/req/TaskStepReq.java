package top.aiolife.record.pojo.req;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 新步骤不传 ID，编辑时保留已有 ID，按数组位置排序。 */
@Data
public class TaskStepReq {
    @Positive
    private Long id;

    @NotBlank
    @Size(max = 100)
    private String title;

    @NotNull
    @Min(0)
    @Max(1)
    private Integer isCompleted;
}
