package top.aiolife.record.pojo.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalDateTime;
import lombok.Data;

/** 项目和未筛选的任务统计。 */
@Data
public class TaskProjectVO {
    private Long id;

    private String name;

    private String icon;

    private String color;

    private String coverKey;

    private Integer version;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

    private Integer totalCount;

    private Integer completedCount;
}
