-- 目的：搭配名称选填，未命名用 NULL 表示，保留非空字符串检查。
-- 前置：PostgreSQL 18+ 已迁移至 V20261224_02，wardrobe_outfit.name 为 VARCHAR(100) NOT NULL。
-- 影响：将原默认值「未命名搭配」精确匹配为 NULL，无法区分手工输入的同名值。保留其他名称、衣物及搭配明细。
-- 重跑：由 Flyway 历史防重，失败后事务回滚，排除原因再重试。
-- 执行：核实目标库并获授权后 mvn -f tools/flyway/pom.xml compile flyway:migrate flyway:validate。
-- 验证：WardrobeOutfitMigrationIT 检查已有搭配及明细、无名新增和清空名称。
ALTER TABLE wardrobe_outfit ALTER COLUMN name DROP NOT NULL;
COMMENT ON COLUMN wardrobe_outfit.name IS '搭配名称，未填写时为空，允许重名';
UPDATE wardrobe_outfit SET name = NULL WHERE name = '未命名搭配';
