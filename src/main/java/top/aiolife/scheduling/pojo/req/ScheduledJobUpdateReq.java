package top.aiolife.scheduling.pojo.req;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 完整替换调度方式、对应的时间参数和启用状态，revision 防止覆盖其他管理员刚保存的设置。 */
@Data
public class ScheduledJobUpdateReq {
    @NotBlank
    private String scheduleType;

    private Integer intervalMs;
    private Integer initialDelayMs;

    @Size(max = 100)
    private String cron;

    @NotNull
    @Min(0)
    @Max(1)
    private Integer isEnabled;

    @NotNull
    @PositiveOrZero
    private Integer revision;
}
