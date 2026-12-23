-- 目的：所有支出必须记录支付方式，按支付方式快速检查历史引用。
-- 前置：PostgreSQL 18+，已执行至 V20261223_01；包括软删除支出在内的支付方式 ID 均为正数。
-- 影响：只收紧列约束并新增引用索引，不回填或删除记录。存在缺失值或非正数时整笔迁移回滚。
-- 重跑：一次性增量，由 Flyway 版本历史防止重复执行。
-- 执行：通过 mvn -f tools/flyway/pom.xml compile flyway:migrate 执行，遇错停止。
SET LOCAL lock_timeout = '5s';

ALTER TABLE expense
  ALTER COLUMN pay_type_id SET NOT NULL,
  ADD CONSTRAINT ck_expense_pay_type_positive CHECK (pay_type_id > 0);

COMMENT ON COLUMN expense.pay_type_id IS '必填支付方式 ID，关联公共或本人 pay_type 基础项，停用后保留历史引用';
COMMENT ON CONSTRAINT ck_expense_pay_type_positive ON expense IS '支付方式 ID 必须为正数，禁止以零替代未选择';

CREATE INDEX idx_expense_pay_type_id ON expense (pay_type_id);
COMMENT ON INDEX idx_expense_pay_type_id IS '删除或变更支付方式前检查全部支出引用，包括软删除记录';
