-- 目的：为学习分类新增多邻国和扇贝单词订阅平台。
-- 前置：PostgreSQL 18+，已执行至 V20261215_01，会员平台表及初始预设已建立。
-- 影响：按编码或名称补齐缺失平台和空图标，保留已有平台 ID、分类、自定义图标、停用和软删除状态。
-- 重跑：已补齐的记录不再匹配，失败由 Flyway 回滚，修正原因后重试。
-- 执行：mvn -f tools/flyway/pom.xml compile flyway:migrate flyway:validate。
-- 验证：新增平台分类为 study，图标键分别为 duolingo、shanbay_words。

WITH presets (id, name, code, sort_order) AS (
  VALUES
    (195047, '多邻国', 'duolingo', 184),
    (195048, '扇贝单词', 'shanbay_words', 185)
), filled_icons AS (
  UPDATE membership_provider AS provider
  SET icon_key = preset.code,
    update_time = CURRENT_TIMESTAMP
  FROM presets AS preset
  WHERE (provider.code = preset.code OR provider.name = preset.name)
    AND provider.is_deleted = 0
    AND provider.icon_key IS NULL
)
INSERT INTO membership_provider (id, name, code, category, icon_key, sort_order)
SELECT preset.id, preset.name, preset.code, 'study', preset.code, preset.sort_order
FROM presets AS preset
WHERE NOT EXISTS (
  SELECT 1
  FROM membership_provider AS provider
  WHERE provider.code = preset.code OR provider.name = preset.name
);
