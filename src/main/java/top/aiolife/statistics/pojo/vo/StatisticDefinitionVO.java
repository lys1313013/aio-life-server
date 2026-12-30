package top.aiolife.statistics.pojo.vo;

import java.util.List;

/** 管理端草稿。 */
public record StatisticDefinitionVO(
        String code,
        String name,
        String source,
        String dateField,
        List<String> relations,
        List<StatisticFieldVO> fields,
        List<StatisticFilterVO> filters) {}
