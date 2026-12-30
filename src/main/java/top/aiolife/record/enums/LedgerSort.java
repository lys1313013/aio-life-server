package top.aiolife.record.enums;

import com.fasterxml.jackson.annotation.JsonCreator;

/** 收支明细的分页排序方式。 */
public enum LedgerSort {
    DATE_DESC,
    DATE_ASC,
    AMOUNT_ASC,
    AMOUNT_DESC,
    TYPE_ASC,
    TYPE_DESC,
    REMARK_ASC,
    REMARK_DESC,
    UPDATED_ASC,
    UPDATED_DESC,
    TRANSACTION_AMOUNT_ASC,
    TRANSACTION_AMOUNT_DESC,
    PAY_TYPE_ASC,
    PAY_TYPE_DESC,
    DESCRIPTION_ASC,
    DESCRIPTION_DESC,
    COUNTERPARTY_ASC,
    COUNTERPARTY_DESC,
    TRANSACTION_ID_ASC,
    TRANSACTION_ID_DESC,
    TRANSACTION_STATUS_ASC,
    TRANSACTION_STATUS_DESC,
    MERCHANT_ORDER_ASC,
    MERCHANT_ORDER_DESC;

    public boolean ascending() {
        return name().endsWith("_ASC");
    }

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static LedgerSort fromParameter(String value) {
        return valueOf(value);
    }
}
