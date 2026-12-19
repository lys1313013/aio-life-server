package top.aiolife.record.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.pojo.entity.BaseEntity;

/** 任务内的有序步骤。 */
@Getter
@Setter
@TableName("task_step")
public class TaskStepEntity extends BaseEntity {
    private Long userId;

    private Long taskId;

    private String title;

    private Integer isCompleted;

    private Integer sortOrder;
}
