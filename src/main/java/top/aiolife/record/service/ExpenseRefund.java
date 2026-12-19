package top.aiolife.record.service;

import java.math.BigDecimal;
import top.aiolife.core.constant.ResponseCodeConst;
import top.aiolife.core.exception.ApiException;

/** 原交易上的累计退款，独立负支出不再记退款。 */
public final class ExpenseRefund {
    private ExpenseRefund() {}

    public static void validate(BigDecimal transaction, BigDecimal refund) {
        if (refund == null) return;
        if (refund.signum() < 0 || refund.stripTrailingZeros().scale() > 2
                || refund.compareTo(new BigDecimal("99999999.99")) > 0) {
            throw new ApiException(ResponseCodeConst.COMMON_FAIL, "请输入有效退款金额，最多两位小数");
        }
        if (refund.signum() > 0 && (transaction == null || refund.compareTo(transaction) > 0)) {
            throw new ApiException(ResponseCodeConst.COMMON_FAIL, "请填写交易金额，退款金额不能超过交易金额");
        }
    }
}
