package top.aiolife.record.pojo.req;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 按版本完整替换项目设置。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class TaskProjectUpdateReq extends TaskProjectCreateReq {
    @NotNull
    @Min(0)
    private Integer version;
}
