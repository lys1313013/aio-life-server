-- 目的：为阅读分类的微信读书订阅平台补齐内置图标和缺失的预设。
-- 前置：PostgreSQL 18+，已执行至 V20261212_01，会员平台表及初始预设已建立。
-- 影响：只补空图标或缺失平台，保留已有平台 ID、分类、自定义图标、停用和软删除状态。
-- 重跑：已补齐的记录不再匹配，失败由 Flyway 回滚，修正原因后重试。
-- 执行：mvn -f tools/flyway/pom.xml compile flyway:migrate flyway:validate。
-- 验证：默认预设的 code、category、icon_key 分别为 weread、reading、weread。

UPDATE membership_provider
SET icon_key = 'weread',
  update_time = CURRENT_TIMESTAMP
WHERE (code = 'weread' OR name = '微信读书')
  AND is_deleted = 0
  AND icon_key IS NULL;

-- 部分已有库的 195038 至 195045 已分配给生活服务平台，缺少微信读书时使用独立 ID。
INSERT INTO membership_provider (id, name, code, category, icon_key, sort_order)
SELECT 195046, '微信读书', 'weread', 'reading', 'weread', 183
WHERE NOT EXISTS (
  SELECT 1 FROM membership_provider WHERE code = 'weread' OR name = '微信读书'
);
