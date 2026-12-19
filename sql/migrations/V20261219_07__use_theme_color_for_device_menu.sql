-- 目的：设备菜单及关联入口使用客户端主题默认色。
-- 前置：PostgreSQL 18+，已执行 V20261219_06。
-- 影响：仅清空电脑与手机组合图标的固定颜色，保留其他菜单配置。
-- 重跑：失败由 Flyway 事务回滚，已清空的颜色不再匹配。
-- 验证：核对 /my-hub/device 的 icon_color 为空，图标、元数据与可见性不变。

UPDATE sys_menu
SET icon_color = NULL,
    update_time = CURRENT_TIMESTAMP
WHERE path = '/my-hub/device'
  AND is_deleted = 0
  AND meta ->> 'icon' = 'svg:device-desktop-phone'
  AND icon_color IS NOT NULL;
