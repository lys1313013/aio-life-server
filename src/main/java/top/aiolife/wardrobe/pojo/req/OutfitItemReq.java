package top.aiolife.wardrobe.pojo.req;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record OutfitItemReq(
        @NotNull(message = "请选择衣物") @Positive(message = "所选衣物无效，请刷新列表后重试")
        Long itemId,

        @Valid @NotNull OutfitLayoutReq flatLayout,
        @Valid @NotNull OutfitLayoutReq wearLayout) {}
