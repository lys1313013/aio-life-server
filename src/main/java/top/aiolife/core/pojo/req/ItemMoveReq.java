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
        @NotNull(message = "请选择要移动的记录") @Positive(message = "要移动的记录无效，请刷新列表后重试")
        Long id,

        @Positive(message = "目标记录无效，请刷新列表后重试") Long targetId,
        @NotNull(message = "请选择移动方向") Boolean after,

        @Min(value = 0, message = "固定状态无效") @Max(value = 1, message = "固定状态无效")
        Integer isPinned) {}
