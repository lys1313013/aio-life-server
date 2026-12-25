package top.aiolife.scheduling.pojo.vo;

import java.time.LocalDateTime;
import lombok.Data;

@Data
public class ScheduledJobVO {
    private Long id;
    private String jobCode;
    private String name;
    private String scheduleType;
    private Integer intervalMs;
    private Integer initialDelayMs;
    private String cron;
    private Integer isEnabled;
    private Integer revision;
    private boolean schedulerEnabled;
    private LocalDateTime nextExecutionTime;
}
