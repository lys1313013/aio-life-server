package top.aiolife.record.pojo.vo;

import lombok.Data;

/** 任务步骤。 */
@Data
public class TaskStepVO {
    private Long id;

    private String title;

    private Integer isCompleted;

    private Integer sortOrder;
}
