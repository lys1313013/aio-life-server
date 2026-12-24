package top.aiolife.statistics.pojo.vo;

import java.util.List;

/** 已选择的视图及指标。 */
public record StatisticMeasureVO(
        String view, String field, String function, List<StatisticFilterVO> filters) {}
