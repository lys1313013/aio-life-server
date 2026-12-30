package top.aiolife.wardrobe.pojo.req;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** 正方形画布，中心及尺寸均为百分比，旋转为角度。 */
public record OutfitLayoutReq(
        @NotNull Double x,
        @NotNull Double y,
        @NotNull Double w,
        @NotNull Double h,
        @NotNull Double r,
        @NotNull @Min(0) Integer z,
        @NotNull Boolean manual,
        @Valid OutfitFrameReq frame) {
    public void validate() {
        if (!(w > 0 && h > 0 && w <= 100 && h <= 100 && Math.abs(r) <= 360)) {
            throw new IllegalArgumentException("衣物尺寸或旋转角度无效");
        }
        double angle = Math.toRadians(r);
        double sin = Math.abs(Math.sin(angle)), cos = Math.abs(Math.cos(angle));
        double halfWidth = (w * cos + h * sin) / 2;
        double halfHeight = (w * sin + h * cos) / 2;
        if (!(Math.abs(x - 50) + halfWidth <= 50.000001 && Math.abs(y - 50) + halfHeight <= 50.000001)) {
            throw new IllegalArgumentException("单品超出搭配画布");
        }
        if (frame != null) {
            frame.validate();
        }
    }
}
