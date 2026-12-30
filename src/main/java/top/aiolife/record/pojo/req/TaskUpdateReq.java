package top.aiolife.record.pojo.req;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 按版本完整替换任务内容与步骤，空值清除相应可选字段。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class TaskUpdateReq extends TaskCreateReq {
    @NotNull
    @Min(0)
    private Integer version;
}
