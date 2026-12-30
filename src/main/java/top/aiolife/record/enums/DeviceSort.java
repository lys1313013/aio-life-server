package top.aiolife.record.enums;

import com.fasterxml.jackson.annotation.JsonCreator;

/** 未指定时按购买日期和 ID 倒序。 */
public enum DeviceSort {
    RATING_DESC,
    RATING_ASC,
    PRICE_DESC,
    PRICE_ASC;

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static DeviceSort fromParameter(String value) {
        return valueOf(value);
    }
}
