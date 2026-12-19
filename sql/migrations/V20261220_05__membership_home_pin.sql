-- 目的：允许用户按订阅记录选择是否固定到首页。
-- 前置：PostgreSQL 18+，通过 Flyway 在 V20261220_04 之后执行。
-- 影响：已有记录和未指定固定状态的新增记录默认不固定，保留到期日期、费用与续费设置。
-- 重跑：失败时事务回滚，排除原因后重试。成功后不重复执行。
-- 验证：PostgresqlMigrationIT 检查原记录保留、默认值、固定切换和越界拒绝。
SET LOCAL lock_timeout = '5s';

ALTER TABLE membership_record
    ADD COLUMN is_pinned smallint NOT NULL DEFAULT 0,
    ADD CONSTRAINT ck_membership_record_is_pinned CHECK (is_pinned IN (0, 1));
COMMENT ON COLUMN membership_record.is_pinned IS '是否固定到首页：0=否，1=是';
COMMENT ON CONSTRAINT ck_membership_record_is_pinned ON membership_record IS '首页固定状态只允许未固定和已固定';
