package top.aiolife.statistics.pojo.req;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** 更新草稿必须携带编辑时的修订号。 */
public record StatisticDraftReq(
        @Valid @NotNull StatisticDefinitionReq definition,
        @NotNull @Min(1) Integer revision) {}
