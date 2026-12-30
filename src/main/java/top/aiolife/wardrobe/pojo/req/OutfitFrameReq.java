package top.aiolife.wardrobe.pojo.req;

import jakarta.validation.constraints.NotNull;

/** 以照片完整显示为 1 倍，偏移按取景框的宽高归一化。 */
public record OutfitFrameReq(
        @NotNull Double zoom, @NotNull Double x, @NotNull Double y) {
    public void validate() {
        double limit = (zoom - 1) / 2 + 0.000001;
        if (!Double.isFinite(zoom) || zoom < 1 || zoom > 4 || !(Math.abs(x) <= limit && Math.abs(y) <= limit)) {
            throw new IllegalArgumentException("衣物取景参数超出范围");
        }
    }
}
