-- PostgreSQL 18+，在 20261231.02 后执行，暂停菜单和个人菜单配置写入。
-- 将字典类型和字典数据移到系统配置之后，保留子菜单 ID、路径、权限和个人设置。
-- 删除配置管理目录及其失效的个人引用。授权差异、额外子项、重定向或有效目录锁会导致回滚。
-- 由 Flyway 执行一次，核实冲突后重试。验证 1800 已移除，1801、1802 的父级均为 1900。
SET LOCAL lock_timeout = '5s';
LOCK TABLE sys_menu, user_secondary_lock_menu, user_quick_nav, user_menu_hidden IN SHARE ROW EXCLUSIVE MODE;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM sys_menu c CROSS JOIN sys_menu s
        WHERE c.id = 1800 AND c.name = 'ConfigManagement' AND c.path = '/config'
          AND s.id = 1900 AND s.name = 'System' AND s.path = '/system'
          AND c.parent_id IS NULL AND s.parent_id IS NULL
          AND c.is_deleted = 0 AND s.is_deleted = 0
          AND c.roles = 'admin' AND s.roles = 'admin' AND c.visible_clients = s.visible_clients
          AND NOT (COALESCE(c.meta, '{}'::jsonb) ? 'requiredBindingPlatform')
          AND NOT (COALESCE(s.meta, '{}'::jsonb) ? 'requiredBindingPlatform')
    ) THEN
        RAISE EXCEPTION '请核实配置管理和系统管理目录的身份、角色、可见端和绑定条件';
    END IF;

    IF (SELECT COUNT(*) FROM sys_menu WHERE parent_id = 1800 AND is_deleted = 0
          AND (id, name, path) IN ((1801, 'sysDictType', '/config-management/sysDictType'),
                                   (1802, 'sysDictData', '/config-management/sysDictData'))) <> 2
       OR EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = 1800 AND id NOT IN (1801, 1802)) THEN
        RAISE EXCEPTION '配置管理目录下的菜单与预期不符，应仅有字典类型和字典数据';
    END IF;

    IF EXISTS (SELECT 1 FROM sys_menu WHERE redirect = '/config')
       OR EXISTS (SELECT 1 FROM user_secondary_lock_menu WHERE menu_id = 1800 AND is_deleted = 0) THEN
        RAISE EXCEPTION '配置管理目录仍被重定向或二级锁引用，请先核实关联';
    END IF;

    UPDATE sys_menu
    SET parent_id = 1900, sort_order = CASE id WHEN 1801 THEN 5 ELSE 6 END, update_time = CURRENT_TIMESTAMP
    WHERE id IN (1801, 1802);

    DELETE FROM user_quick_nav WHERE menu_id = 1800;
    DELETE FROM user_menu_hidden WHERE menu_id = 1800;
    DELETE FROM user_secondary_lock_menu WHERE menu_id = 1800 AND is_deleted = 1;
    DELETE FROM sys_menu WHERE id = 1800;
END $$;
