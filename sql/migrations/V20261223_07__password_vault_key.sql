-- 目的：保存客户端封装的密码库密钥，区分空库、待迁移库和已初始化库。
-- 前置：PostgreSQL 18+，已执行 V20261223_06。保留所有原始记录，包括逻辑删除行。
-- 影响：仅新增空表并更正列注释。密文由用户在 Web 验证加密备份后一次性迁移。
-- 执行：核实目标库并获得授权后 mvn -f tools/flyway/pom.xml compile flyway:migrate flyway:validate。
-- 重跑：由 Flyway 历史防重，失败事务整体回滚。验证见 PasswordVaultKeyMigrationIT。
CREATE TABLE password_vault_key (
    user_id BIGINT PRIMARY KEY,
    wrapped_key VARCHAR(188) NOT NULL,
    CONSTRAINT ck_password_vault_key_format CHECK (wrapped_key ~ '^k1[.][0-9a-f]{64}[.][0-9a-f]{120}$')
);
COMMENT ON TABLE password_vault_key IS '密码库密钥封装，每位用户一份，注销时清理';
COMMENT ON COLUMN password_vault_key.user_id IS '所属用户ID';
COMMENT ON COLUMN password_vault_key.wrapped_key IS '版本、派生盐、随机数、客户端加密的库密钥及认证标签';
COMMENT ON COLUMN password_vault.salt IS '记录随机标识，绑定密码和备注密文；迁移前为旧密钥派生盐';
