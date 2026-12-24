package top.aiolife.statistics.pojo.req;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 条件值用字符串传输，按字段类型解析。 */
public record StatisticFilterReq(
        @NotBlank @Size(max = 48) String field,
        @NotBlank @Size(max = 8) String operator,
        @NotBlank @Size(max = 120) String value) {}
