package top.aiolife.bankcard.pojo.req;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** 相对于目标卡片移动，分页和筛选不改变全局排序范围。 */
public record BankCardMoveReq(
        @NotNull(message = "请选择要移动的银行卡") @Positive(message = "要移动的银行卡无效，请刷新列表后重试")
        Long id,

        @NotNull(message = "请选择目标银行卡") @Positive(message = "目标银行卡无效，请刷新列表后重试")
        Long targetId,

        @NotNull(message = "请选择移动方向") Boolean after) {}
