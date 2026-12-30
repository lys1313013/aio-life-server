package top.aiolife.record.api;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import top.aiolife.record.pojo.req.ExpenseCreateReq;
import top.aiolife.record.pojo.req.ExpenseUpdateReq;
import top.aiolife.record.pojo.req.IncomeCreateReq;
import top.aiolife.record.pojo.req.IncomeUpdateReq;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LedgerAmountValidationTest {

    @Test
    void 新增和更新收支均限制金额精度且保留可选字段() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            Validator validator = factory.getValidator();
            for (var type : List.of(ExpenseCreateReq.class, ExpenseUpdateReq.class)) {
                checkPrecision(validator, type, "transactionAmount", "bookkeepingAmount", "refundAmount");
                assertTrue(
                        validator.validateValue(type, "transactionAmount", null).isEmpty());
                assertTrue(validator.validateValue(type, "refundAmount", null).isEmpty());
                assertTrue(validator
                        .validateValue(type, "bookkeepingAmount", new BigDecimal("-0.01"))
                        .isEmpty());
            }
            for (var type : List.of(IncomeCreateReq.class, IncomeUpdateReq.class)) {
                checkPrecision(validator, type, "grossAmount", "taxAmount");
                assertTrue(validator.validateValue(type, "taxAmount", null).isEmpty());
            }
        }
    }

    private void checkPrecision(Validator validator, Class<?> type, String... fields) {
        for (String field : fields) {
            for (String value : List.of("0", "0.1", "0.01", "99999999.99")) {
                assertTrue(
                        validator
                                .validateValue(type, field, new BigDecimal(value))
                                .isEmpty(),
                        field + "=" + value);
            }
            for (String value : List.of("1.005", "1.230", "100000000")) {
                assertFalse(
                        validator
                                .validateValue(type, field, new BigDecimal(value))
                                .isEmpty(),
                        field + "=" + value);
            }
        }
    }
}
