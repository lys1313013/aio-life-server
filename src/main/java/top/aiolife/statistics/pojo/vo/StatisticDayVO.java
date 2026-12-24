package top.aiolife.statistics.pojo.vo;

import java.math.BigDecimal;

/** 有来源记录的日期及聚合值。 */
public record StatisticDayVO(
        String date, BigDecimal value) {}
