package top.aiolife.core.pojo.req;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** 只移动一条记录，after 为 true 时插到目标之后，否则插到之前。 */
public record ItemMoveReq(
        @NotNull @Positive Long id,
        @NotNull @Positive Long targetId,
        @NotNull Boolean after) {}
