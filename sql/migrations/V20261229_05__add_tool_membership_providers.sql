-- 目的：补充工具类订阅平台和分类注释。
-- 前置：PostgreSQL 18+，已执行至 V20261229_04。
-- 影响：按编码或名称补齐缺失平台和空图标，保留原分类、排序、停用和软删除状态，不修改个人订阅。
-- 重跑：已补齐的平台不再匹配，失败由 Flyway 回滚，修正后重试。
-- 执行：mvn -f tools/flyway/pom.xml compile flyway:migrate flyway:validate。
-- 验证：新增平台分类为 tool，图标键与平台编码一致，已有自定义配置保持不变。

COMMENT ON COLUMN membership_provider.category IS '默认分类：video 视频、music 音乐、shopping 购物、lifestyle 生活服务、cloud 云盘、reading 阅读、study 学习、tool 工具、game 游戏、AI 人工智能、other 其他';
COMMENT ON COLUMN membership_record.category IS '分类：video 视频、music 音乐、shopping 购物、lifestyle 生活服务、cloud 云盘、reading 阅读、study 学习、tool 工具、game 游戏、AI 人工智能、other 其他';

WITH presets (id, name, code, sort_order) AS (
  VALUES
    (195049, 'Typora', 'typora', 186),
    (195050, '滴答清单', 'dida365', 187),
    (195051, 'Obsidian', 'obsidian', 188),
    (195052, 'Notion', 'notion', 189)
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
SELECT preset.id, preset.name, preset.code, 'tool', preset.code, preset.sort_order
FROM presets AS preset
WHERE NOT EXISTS (
  SELECT 1
  FROM membership_provider AS provider
  WHERE provider.code = preset.code OR provider.name = preset.name
);
