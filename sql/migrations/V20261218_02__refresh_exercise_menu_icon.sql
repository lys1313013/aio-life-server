-- 目的：运动记录菜单及关联首页卡片使用轻跑图标。
-- 前置：PostgreSQL 18+，已执行 V20261218_01，Web 和移动端已包含 tabler:run。
-- 影响：仅替换未删除菜单的原图标，补齐空颜色，保留自定义颜色、其他元数据和权限。
-- 重跑：失败由 Flyway 事务回滚，排除原因后重试。已替换的菜单不再匹配。
-- 验证：检查 /record/exercise 的 meta.icon、icon_color 及其他菜单属性。

UPDATE sys_menu
SET meta = jsonb_set(meta, '{icon}', '"tabler:run"'),
    icon_color = COALESCE(NULLIF(icon_color, ''), '#4D9470'),
    update_time = CURRENT_TIMESTAMP
WHERE path = '/record/exercise'
  AND is_deleted = 0
  AND meta ->> 'icon' = 'mdi:run-fast';
