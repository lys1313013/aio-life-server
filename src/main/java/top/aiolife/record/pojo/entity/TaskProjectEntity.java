package top.aiolife.record.pojo.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.pojo.entity.BaseEntity;

/** 任务项目。 */
@Getter
@Setter
@TableName("task_project")
public class TaskProjectEntity extends BaseEntity {
    private Long userId;

    private String name;

    private String icon;

    private String color;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String coverKey;

    private Integer version;
}
