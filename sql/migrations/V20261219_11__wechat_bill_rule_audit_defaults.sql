-- 目的：补齐微信账单公共分类规则的创建和更新时间默认值。
-- 前置：PostgreSQL 18+，已执行 V20261219_10，两列均为非空时间戳。
-- 影响：插入时省略时间列则使用当前事务时间，不回填已有数据，更新仍由应用写入时间。
-- 重跑：重复设置相同默认值不改变已有记录，事务失败回滚后可重试。
-- 执行：mvn -f tools/flyway/pom.xml compile flyway:migrate
-- 验证：PostgresqlMigrationIT 在隔离库中省略两列插入规则，确认两列均为当前事务时间。
SET LOCAL lock_timeout = '5s';
ALTER TABLE wechat_bill_rule
  ALTER COLUMN create_time SET DEFAULT CURRENT_TIMESTAMP,
  ALTER COLUMN update_time SET DEFAULT CURRENT_TIMESTAMP;
