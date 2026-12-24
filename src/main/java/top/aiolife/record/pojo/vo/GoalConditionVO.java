package top.aiolife.record.pojo.vo;

import java.math.BigDecimal;
import top.aiolife.statistics.pojo.vo.StatisticMeasureVO;

/** 单项达标要求。 */
public record GoalConditionVO(
        StatisticMeasureVO measure, BigDecimal value) {}
