package top.aiolife.record.pojo.req;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** 将公共分类移动到同一上级下的目标分类前或后。 */
public record TimeTrackerCategoryAdminMoveReq(
        @NotNull @Positive Long id,
        @NotNull @Positive Long targetId,
        @NotNull Boolean after) {}
