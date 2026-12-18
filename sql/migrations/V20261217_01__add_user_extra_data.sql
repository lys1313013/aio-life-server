-- 目的：为用户增加通用扩展属性，保存登录账号的年度自助修改次数。
-- 前置：PostgreSQL 18+，按 Flyway 版本顺序执行，sys_user 已存在。
-- 影响：已有用户和新用户均以空对象开始，不修改现有账号、昵称或登录凭证。
-- 重跑：由 Flyway 登记版本，失败时整笔事务回滚，修复原因后重试。
-- 执行：mvn -f tools/flyway/pom.xml compile flyway:migrate flyway:validate。
-- 验证：检查既有用户名保持不变、extra_data 默认空对象，非对象值被约束拒绝。

ALTER TABLE sys_user
  ADD COLUMN extra_data JSONB NOT NULL DEFAULT '{}'::JSONB,
  ADD CONSTRAINT ck_sys_user_extra_data_object CHECK (jsonb_typeof(extra_data) = 'object');

COMMENT ON COLUMN sys_user.extra_data IS '用户扩展属性，空对象表示暂无补充属性。usernameChange.year 为最近自助修改登录账号的北京时间自然年，count 为当年成功次数（最多两次），无该节点表示从未修改';
COMMENT ON CONSTRAINT ck_sys_user_extra_data_object ON sys_user IS '用户扩展属性必须为 JSON 对象，支持按业务节点独立更新';
