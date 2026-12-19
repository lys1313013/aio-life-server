-- 目的：在系统管理下增加 Web、移动端共用的衣橱公共分类管理入口。
-- 前置：PostgreSQL 18+，已执行 V20261219_01，系统管理菜单存在。
-- 影响：只新增管理员菜单，不改动公共分类、个人分类和衣物。
-- 重跑：由 Flyway 事务管理，失败回滚，排除菜单冲突后重试。
-- 验证：检查 /system/wardrobe-categories 的父菜单、角色、组件及双端可见性。
-- 没有启用系统管理的环境不创建孤立入口。
INSERT INTO sys_menu (id, parent_id, name, path, component, meta, roles, sort_order, visible_clients, is_deleted, create_time, update_time)
SELECT 1913, parent.id,
        'WardrobeCategoryAdmin', '/system/wardrobe-categories', 'system/wardrobe-categories/index',
        '{"icon":"ant-design:skin-outlined","title":"衣橱分类","authority":["admin"]}',
        'admin', 15, 3, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM sys_menu AS parent
WHERE parent.path = '/system' AND parent.is_deleted = 0;
