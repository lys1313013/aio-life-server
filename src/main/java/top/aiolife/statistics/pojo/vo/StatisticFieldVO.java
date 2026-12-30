package top.aiolife.statistics.pojo.vo;

import java.util.List;

/** 字段描述，relation 为空表示主表字段。 */
public record StatisticFieldVO(
        String code,
        String name,
        String unit,
        String kind,
        String relation,
        String dictionary,
        boolean filterable,
        List<String> functions,
        List<StatisticOptionVO> options) {}
