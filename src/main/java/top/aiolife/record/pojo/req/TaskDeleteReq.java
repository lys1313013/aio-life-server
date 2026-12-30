package top.aiolife.record.pojo.req;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** 删除前核对客户端读取到的版本。 */
@Data
public class TaskDeleteReq {
    @NotNull
    @Min(0)
    private Integer version;
}
