-- PostgreSQL 18+，依赖 20261220.02，expense 已有独立的交易金额和记账金额，尚无退款字段。
-- 保留历史金额和备注，差额可能来自手工调整，故不推算退款。事务失败回滚，排除原因后由 Flyway 重试，成功后不重跑。
-- 验证旧记录退款为空、原有金额不变，部分及全额退款可写入，负数和超出交易金额的退款被拒绝。
ALTER TABLE expense ADD COLUMN refund_amount numeric(10,2);
COMMENT ON COLUMN expense.refund_amount IS '原交易累计退款金额（人民币元），NULL 表示未记录，0 表示未退款，统计只使用记账金额';
-- 正数退款须有足额的原交易。跨账单独立负支出不重复登记退款。
ALTER TABLE expense ADD CONSTRAINT ck_expense_refund_amount CHECK (
    refund_amount IS NULL OR refund_amount = 0 OR
    (refund_amount > 0 AND transaction_amount IS NOT NULL AND refund_amount <= transaction_amount)
);
