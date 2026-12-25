package top.aiolife.scheduling.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import top.aiolife.core.pojo.entity.BaseEntity;

/** 定时任务配置。 */
@Getter
@Setter
@ToString
@TableName("sys_scheduled_job")
public class ScheduledJobEntity extends BaseEntity {
    private String jobCode;
    private String name;
    private String scheduleType = "CRON";
    private Integer intervalMs;
    private Integer initialDelayMs;
    private String cron;
    private LocalDateTime nextTriggerTime;
    private Integer isEnabled;
    private Integer revision;
}
