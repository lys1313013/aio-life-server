package top.aiolife.record.service;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import top.aiolife.core.constant.ResponseCodeConst;
import top.aiolife.core.exception.ApiException;
import top.aiolife.record.mapper.IExpenseMapper;
import top.aiolife.record.pojo.req.ExpenseCreateReq;

/** 原交易上的累计退款，独立负支出不再记退款。 */
public final class ExpenseRefund {
    private static final Pattern REFUND_ID = Pattern.compile("[^_\\s]+_[^_\\s]\\S*", Pattern.UNICODE_CHARACTER_CLASS);

    private ExpenseRefund() {}

    public static void validate(BigDecimal transaction, BigDecimal refund) {
        if (refund == null) {
            return;
        }
        if (refund.signum() < 0
                || refund.stripTrailingZeros().scale() > 2
                || refund.compareTo(new BigDecimal("99999999.99")) > 0) {
            throw new ApiException(ResponseCodeConst.COMMON_FAIL, "请输入有效退款金额，最多两位小数");
        }
        if (refund.signum() > 0 && (transaction == null || refund.compareTo(transaction) > 0)) {
            throw new ApiException(ResponseCodeConst.COMMON_FAIL, "请填写交易金额，退款金额不能超过交易金额");
        }
    }

    /** 仅含累计退款金额的记录没有可核对的批次，不能与同一原交易的独立退款自动合并。 */
    public static void checkImport(IExpenseMapper expenses, long userId, List<ExpenseCreateReq> rows) {
        Map<String, Set<String>> incoming = new HashMap<>();
        for (var row : rows) {
            String transaction = row.getTransactionId();
            List<String> ids = row.getAlipayRefundIds();
            boolean cumulative =
                    row.getRefundAmount() != null && row.getRefundAmount().signum() > 0;
            boolean standalone = row.getTransactionAmount() != null
                    && row.getTransactionAmount().signum() < 0;
            if (ids == null) {
                if (cumulative && transaction != null && !transaction.isBlank()) {
                    addRefunds(incoming, transaction, List.of());
                } else if (standalone && "退款成功".equals(row.getTransactionStatus())) {
                    throw invalidRefund();
                }
                continue;
            }
            if (ids.isEmpty()
                    || transaction == null
                    || (!standalone && !cumulative)
                    || (standalone && (ids.size() != 1 || !transaction.equals(ids.getFirst())))) {
                throw invalidRefund();
            }
            for (String id : ids) {
                if (id == null
                        || id.length() > 100
                        || !REFUND_ID.matcher(id).matches()
                        || (!standalone && !transaction.equals(original(id)))) {
                    throw invalidRefund();
                }
            }
            addRefunds(incoming, original(ids.getFirst()), ids);
        }
        if (incoming.isEmpty()) {
            return;
        }
        expenses.lockRefundImport(userId);
        for (var existing : expenses.refundsByOriginal(userId, List.copyOf(incoming.keySet()))) {
            var ids = existing.getAlipayRefundIds();
            if (ids != null) {
                checkOverlap(incoming.get(original(ids.getFirst())), ids);
            } else if (existing.getRefundAmount() != null
                    && existing.getRefundAmount().signum() > 0) {
                checkOverlap(incoming.get(existing.getTransactionId()), List.of());
            } else {
                String id = existing.getTransactionId();
                checkOverlap(incoming.get(original(id)), List.of(id));
            }
        }
    }

    private static String original(String id) {
        int split = id.indexOf('_');
        return split < 0 ? id : id.substring(0, split);
    }

    private static void addRefunds(Map<String, Set<String>> incoming, String original, List<String> ids) {
        Set<String> batches = incoming.get(original);
        if (batches == null) {
            batches = new HashSet<>();
            incoming.put(original, batches);
        } else {
            checkOverlap(batches, ids);
        }
        for (String id : ids) {
            if (!batches.add(id)) {
                throw duplicate(id);
            }
        }
    }

    private static void checkOverlap(Set<String> incoming, List<String> existing) {
        if (incoming == null) {
            return;
        }
        if (incoming.isEmpty() || existing.isEmpty()) {
            throw new ApiException(ResponseCodeConst.COMMON_FAIL, "同一交易已有退款但缺少批次明细，请核对后再导入");
        }
        for (String id : existing) {
            if (incoming.contains(id)) {
                throw duplicate(id);
            }
        }
    }

    private static ApiException invalidRefund() {
        return new ApiException(ResponseCodeConst.PARAM_FAIL, "支付宝退款单号无效或与原交易不匹配");
    }

    private static ApiException duplicate(String id) {
        return new ApiException(ResponseCodeConst.COMMON_FAIL, "退款已计入支出，请核对退款单号 " + id);
    }
}
