-- 目的：保留支付宝手机账单中已计入支出的退款单号，避免重叠导入重复冲减。
-- 前置：PostgreSQL 18+，已完成 V20261226_01。先迁移，再更新后端及两端导入器。
-- 影响：新增可空列，不回填历史批次，不修改金额。历史累计退款无法反推出具体单号。
-- 重跑：Flyway 成功后不重复执行，失败由事务回滚，排除原因后重试。
-- 执行：通过 mvn -f tools/flyway/pom.xml compile flyway:migrate 执行。
ALTER TABLE expense ADD COLUMN alipay_refund_ids JSONB;
COMMENT ON COLUMN expense.alipay_refund_ids IS '本笔支出已计入的支付宝完整退款单号数组，独立负支出仅含自身单号，NULL 表示无批次明细';
ALTER TABLE expense ADD CONSTRAINT ck_expense_alipay_refund_ids CHECK (
  alipay_refund_ids IS NULL OR (
    JSONB_TYPEOF(alipay_refund_ids) = 'array'
    AND JSONB_ARRAY_LENGTH(alipay_refund_ids) > 0
    AND NOT JSONB_PATH_EXISTS(alipay_refund_ids, 'strict $[*] ? (@.type() != "string" || !(@ like_regex "^[^_]+_[^_].*$"))')
  )
);
COMMENT ON CONSTRAINT ck_expense_alipay_refund_ids ON expense IS '有批次明细时须为非空的原交易号加批次号字符串数组';

CREATE INDEX idx_expense_refund_original ON expense
  (user_id, SPLIT_PART(COALESCE(alipay_refund_ids ->> 0, transaction_id), '_', 1))
  WHERE is_deleted = 0 AND (alipay_refund_ids IS NOT NULL OR refund_amount > 0 OR (transaction_status = '退款成功' AND transaction_amount < 0));
COMMENT ON INDEX idx_expense_refund_original IS '按用户及原交易号查找有效退款，包含仅有累计金额或独立负支出的历史记录';
