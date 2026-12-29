package top.aiolife.core.pojo.req;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * 相对目标移动一条记录，after 为 true 放在目标之后。isPinned 指定目标组（1 固定、0 未固定）。
 * 无锚点时必须指定组，after 为 true 放在组尾，否则放在组首。
 */
public record ItemMoveReq(
        @NotNull @Positive Long id,
        @Positive Long targetId,
        @NotNull Boolean after,
        @Min(0) @Max(1) Integer isPinned) {}
