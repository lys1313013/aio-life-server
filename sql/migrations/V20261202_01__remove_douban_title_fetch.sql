-- 目的：移除已停用的豆瓣标题补全队列。
-- 前置：PostgreSQL 18+，已应用 V20261201_01；运行实例已升级到不访问该队列的版本。
-- 影响：移除两张表的调度列及依赖索引，保留现有记录和标题，不回填。
-- 重跑：由 Flyway 版本历史管理；失败后事务回滚，处理失败原因后重试。
-- 执行与验证：通过 mvn -f tools/flyway/pom.xml compile flyway:migrate flyway:validate 执行，
-- 核对两张表的调度列及对应的轮询索引均已移除。
ALTER TABLE movie
  DROP COLUMN douban_title_fetch_at,
  DROP COLUMN douban_title_fetch_attempts;

ALTER TABLE read_record
  DROP COLUMN douban_title_fetch_at,
  DROP COLUMN douban_title_fetch_attempts;
