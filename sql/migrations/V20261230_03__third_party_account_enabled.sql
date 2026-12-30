-- PostgreSQL 18+，在 V20261230_02 后执行，原绑定表尚无 is_enabled 列。
-- 现有及新增绑定默认启用，无需另行回填。停用保留凭证、元数据及原有的用户和平台唯一约束。
-- 事务失败自动回滚，核实表结构后由 Flyway 重试。成功后不重复执行。
-- 验证已有账号和凭证不变，is_enabled 初始为 1，只接受 0 或 1。
ALTER TABLE user_third_party_account
  ADD COLUMN is_enabled SMALLINT NOT NULL DEFAULT 1,
  ADD CONSTRAINT ck_user_third_party_account_is_enabled CHECK (is_enabled IN (0, 1));

COMMENT ON COLUMN user_third_party_account.is_enabled IS '是否启用绑定，1 启用，0 停用并保留账号和凭证';
COMMENT ON CONSTRAINT ck_user_third_party_account_is_enabled ON user_third_party_account IS '绑定状态限于停用或启用';
