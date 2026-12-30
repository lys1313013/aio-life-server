package top.aiolife.statistics.pojo.vo;

import com.fasterxml.jackson.annotation.JsonInclude;

/** 目录、日期和筛选选项。 */
public record StatisticOptionVO(
        String code,
        String name,
        @JsonInclude(JsonInclude.Include.NON_NULL) String parentId) {
    public StatisticOptionVO(String code, String name) {
        this(code, name, null);
    }
}
