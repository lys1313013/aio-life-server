package top.aiolife.record.pojo.vo;

import java.time.LocalDate;
import java.util.List;

/** 周期配置，省略表示一次性目标。 */
public record GoalCycleVO(
        int interval,
        String scope,
        List<Integer> dates,
        List<LocalDate> excluded,
        String mode,
        int required,
        List<GoalConditionVO> conditions) {}
