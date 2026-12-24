package top.aiolife.statistics.pojo.vo;

import java.math.BigDecimal;
import java.util.List;

/** 周期聚合值，按天查询可同时获得每日数值。 */
public record StatisticResultVO(
        BigDecimal value, List<StatisticDayVO> days, String label, String unit) {}
