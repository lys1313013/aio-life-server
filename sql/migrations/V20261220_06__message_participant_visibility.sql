-- 目的：分别记录发送人和接收人是否从自己的消息中删除该条记录。
-- 前置：PostgreSQL 18+，通过 Flyway 在 V20261220_05 后执行。
-- 影响：已有消息不回填删除人，两个标志默认 0，保留原有全局删除状态及已读状态。
-- 重跑：失败时事务回滚，排除原因后重试。成功后不重复执行。
-- 验证：PostgresqlMigrationIT 核对已有消息及约束，PostgresqlRegressionIntegrationTest 核对收发双方可见性。
SET LOCAL lock_timeout = '5s';

ALTER TABLE message
  ADD COLUMN sender_hidden SMALLINT NOT NULL DEFAULT 0,
  ADD COLUMN receiver_hidden SMALLINT NOT NULL DEFAULT 0,
  ADD CONSTRAINT ck_message_sender_hidden CHECK (sender_hidden IN (0, 1)),
  ADD CONSTRAINT ck_message_receiver_hidden CHECK (receiver_hidden IN (0, 1));

COMMENT ON COLUMN message.sender_hidden IS '发送人是否已从自己的消息中删除：0=否，1=是，系统通知固定为0';
COMMENT ON COLUMN message.receiver_hidden IS '接收人是否已从自己的消息中删除：0=否，1=是';
COMMENT ON CONSTRAINT ck_message_sender_hidden ON message IS '限制发送人删除标志为0或1';
COMMENT ON CONSTRAINT ck_message_receiver_hidden ON message IS '限制接收人删除标志为0或1';
