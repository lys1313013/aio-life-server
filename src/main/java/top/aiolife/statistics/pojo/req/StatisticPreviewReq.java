package top.aiolife.statistics.pojo.req;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/** 按管理员本人数据预览尚未发布的定义。 */
public record StatisticPreviewReq(
        @Valid @NotNull StatisticDefinitionReq definition,
        @Valid @NotNull StatisticQueryReq query) {}
