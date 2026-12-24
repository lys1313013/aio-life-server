package top.aiolife.statistics.pojo.vo;


/** 已设置的筛选条件。 */
public record StatisticFilterVO(
        String field, String operator, String value) {}
