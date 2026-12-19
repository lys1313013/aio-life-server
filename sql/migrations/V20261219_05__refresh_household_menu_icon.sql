-- 目的：生活用品菜单使用洗护套装图标和蓝紫色。
-- 前置：PostgreSQL 18+，已执行 V20261219_04，两端已包含 svg:household。
-- 影响：仅替换未删除菜单的原购物袋，保留自定义颜色、其他元数据和权限。
-- 重跑：失败由 Flyway 事务回滚，排除原因后重试。已替换的菜单不再匹配。
-- 验证：检查 /household 的 meta.icon、icon_color、标题及客户端可见性。

UPDATE sys_menu
SET meta = jsonb_set(meta, '{icon}', '"svg:household"'),
    icon_color = COALESCE(NULLIF(icon_color, ''), '#687BD1'),
    update_time = CURRENT_TIMESTAMP
WHERE path = '/household'
  AND is_deleted = 0
  AND meta ->> 'icon' = 'lucide:shopping-bag';
