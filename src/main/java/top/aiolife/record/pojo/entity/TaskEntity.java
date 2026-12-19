package top.aiolife.record.pojo.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.pojo.entity.BaseEntity;

/** 可独立存在的任务。 */
@Getter
@Setter
@TableName("task")
public class TaskEntity extends BaseEntity {
    private Long userId;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long projectId;

    private String title;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String remark;

    private Integer status;

    private Integer priority;

    private Integer isStarred;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDate plannedDate;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime startTime;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime endTime;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDate dueDate;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String coverKey;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime completedAt;

    private Integer version;
}
