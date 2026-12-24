package top.aiolife.statistics.pojo.vo;

import java.util.List;

/** 用户可见的已发布数据源。 */
public record StatisticViewVO(
        String code, String name, String dateName, List<StatisticFieldVO> fields) {}
