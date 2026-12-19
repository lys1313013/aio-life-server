-- 目的：成就图鉴从个人中心进入，荣誉使用原图鉴的双色奖杯。
-- 前置：PostgreSQL 18+，在 V20261220_06 后执行。
-- 影响：保留菜单 ID、角色、客户端和个人菜单锁。图鉴作为独立隐藏路由，不再继承记录目录锁。
-- 重跑：失败由事务回滚，已迁移的路径和已替换或自定义的图标不重复更新。
-- 验证：PostgresqlMigrationIT 核对图鉴入口、荣誉图标及其他记录菜单。

UPDATE sys_menu
SET parent_id = NULL,
    path = '/profile/achievement',
    meta = meta || '{"hideInMenu":true}'::jsonb ||
           CASE WHEN meta ->> 'icon' = 'ph:trophy-duotone'
                THEN '{"icon":"ph:star-duotone"}'::jsonb ELSE '{}'::jsonb END,
    update_time = CURRENT_TIMESTAMP
WHERE path = '/record/achievement' AND is_deleted = 0;

UPDATE sys_menu
SET meta = jsonb_set(meta, '{icon}', '"ph:trophy-duotone"'),
    icon_color = COALESCE(NULLIF(icon_color, ''), '#C17A19'),
    update_time = CURRENT_TIMESTAMP
WHERE path = '/my-hub/honor' AND is_deleted = 0 AND meta ->> 'icon' = 'mdi:trophy-outline';
