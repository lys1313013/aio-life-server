-- 目的：设备菜单及关联首页卡片使用电脑与手机组合图标。
-- 前置：PostgreSQL 18+，已执行 V20261219_05，两端已包含 svg:device-desktop-phone。
-- 影响：只替换未删除设备菜单的默认图标，保留颜色、自定义图标、其他元数据和权限。
-- 重跑：失败由 Flyway 事务回滚，已替换的菜单不再匹配。
-- 验证：核对 /my-hub/device 的 meta.icon、颜色及其余菜单属性。

UPDATE sys_menu
SET meta = jsonb_set(meta, '{icon}', '"svg:device-desktop-phone"'),
    update_time = CURRENT_TIMESTAMP
WHERE path = '/my-hub/device'
  AND is_deleted = 0
  AND meta ->> 'icon' = 'mdi:monitor-dashboard';
