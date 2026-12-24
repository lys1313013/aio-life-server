package top.aiolife.statistics.pojo.req;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 已发布视图上的单个聚合，不含任何物理表名或 SQL。 */
public record StatisticMeasureReq(
        @NotBlank @Size(max = 48) String view,
        @NotBlank @Size(max = 48) String field,
        @NotBlank @Size(max = 16) String function,
        @NotNull @Size(max = 12) List<@Valid @NotNull StatisticFilterReq> filters) {}
