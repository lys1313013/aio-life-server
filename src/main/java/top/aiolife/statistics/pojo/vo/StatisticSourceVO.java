package top.aiolife.statistics.pojo.vo;

import java.util.List;

/** 管理员可以选择的主表、日期、关联及开放字段。 */
public record StatisticSourceVO(
        String code,
        String name,
        List<StatisticOptionVO> dates,
        List<StatisticOptionVO> relations,
        List<StatisticFieldVO> fields) {}
