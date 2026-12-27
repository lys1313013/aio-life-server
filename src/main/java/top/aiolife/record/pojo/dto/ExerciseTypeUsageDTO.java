package top.aiolife.record.pojo.dto;

import lombok.Data;

/** 当前用户各运动项目按最近日期和不同运动天数分别排名。 */
@Data
public class ExerciseTypeUsageDTO {
    private Long exerciseTypeId;
    private Integer recentRank;
    private Integer frequentRank;
}
