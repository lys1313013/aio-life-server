package top.aiolife.statistics.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.pojo.entity.BaseEntity;

/** 管理员的草稿和正式定义分别保存，未发布编辑不会改变统计结果。 */
@Getter
@Setter
@TableName("statistic_view")
public class StatisticViewEntity extends BaseEntity {
    private String code;
    private String draft;
    private String published;
    private Integer enabled;
    private Integer revision;
}
