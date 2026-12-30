package top.aiolife.record.pojo.req;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** 将公共分类移动到同一上级下的目标分类前或后。 */
public record TimeTrackerCategoryAdminMoveReq(
        @NotNull(message = "请选择要移动的分类") @Positive(message = "要移动的分类无效，请刷新列表后重试")
        Long id,

        @NotNull(message = "请选择目标分类") @Positive(message = "目标分类无效，请刷新列表后重试")
        Long targetId,

        @NotNull(message = "请选择移动方向") Boolean after) {}
