package top.aiolife.wardrobe.enums;

import com.fasterxml.jackson.annotation.JsonCreator;

/** 未指定时按创建时间和 ID 倒序。 */
public enum WardrobeSort {
    RATING_DESC,
    RATING_ASC,
    PRICE_DESC,
    PRICE_ASC;

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static WardrobeSort fromParameter(String value) {
        return valueOf(value);
    }
}
