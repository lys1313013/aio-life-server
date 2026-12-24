package top.aiolife.wardrobe.pojo.req;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record OutfitItemReq(
        @NotNull @Positive Long itemId,
        @Valid @NotNull OutfitLayoutReq flatLayout,
        @Valid @NotNull OutfitLayoutReq wearLayout) {
}
