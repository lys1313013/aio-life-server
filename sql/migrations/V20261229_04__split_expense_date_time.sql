-- 目的：支出按日期记账，允许不填时刻，真实零点仍可单独表示。
-- 前置：PostgreSQL 18+，已执行 V20261229_03，expense_time 为非空本地时间戳。
-- 影响：锁表拆分所有支出（含软删除）的日期和时分秒，重建列表索引，更新统计视图的日期字段。
-- 重跑：由 Flyway 版本防重，失败整笔回滚，核对锁与原结构后重试。
-- 执行：通过独立 Flyway 入口先迁移再部署。用 ExpenseDateTimeMigrationIT 核对升级、原值和约束。
SET LOCAL lock_timeout = '5s';

ALTER TABLE expense ADD COLUMN expense_date DATE;
UPDATE expense SET expense_date = expense_time::DATE;
DROP INDEX expense_idx_user_deleted_time;
ALTER TABLE expense
  ALTER COLUMN expense_date SET NOT NULL,
  ALTER COLUMN expense_time DROP NOT NULL,
  ALTER COLUMN expense_time TYPE TIME(0) WITHOUT TIME ZONE USING expense_time::TIME(0),
  ADD CONSTRAINT ck_expense_time_of_day CHECK (expense_time < TIME '24:00:00');

COMMENT ON COLUMN expense.expense_date IS '支出发生的本地日期，用于筛选、分组和统计';
COMMENT ON COLUMN expense.expense_time IS '支出当天的本地时刻，精确到秒，NULL 表示只记日期，00:00:00 表示零点';
COMMENT ON CONSTRAINT ck_expense_time_of_day ON expense IS '时刻必须在当天内，次日零点不能写成 24:00:00';
CREATE INDEX idx_expense_user_date_time ON expense (user_id, is_deleted, expense_date DESC, expense_time DESC NULLS LAST, id DESC);
COMMENT ON INDEX idx_expense_user_date_time IS '按用户和删除状态查询支出，同日未填时刻的记录排在有时刻的记录之后';

-- 草稿和发布快照可能不同，只改动各自引用的支出日期，保留其余配置。
UPDATE statistic_view
SET draft = CASE WHEN draft @> '{"source":"expense","dateField":"expenseTime"}'::JSONB
      THEN jsonb_set(draft, '{dateField}', '"expenseDate"') ELSE draft END,
    published = CASE WHEN published @> '{"source":"expense","dateField":"expenseTime"}'::JSONB
      THEN jsonb_set(published, '{dateField}', '"expenseDate"') ELSE published END,
    revision = revision + 1,
    update_time = CURRENT_TIMESTAMP
WHERE draft @> '{"source":"expense","dateField":"expenseTime"}'::JSONB
   OR published @> '{"source":"expense","dateField":"expenseTime"}'::JSONB;
