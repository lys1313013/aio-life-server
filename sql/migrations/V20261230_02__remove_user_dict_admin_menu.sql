-- PostgreSQL 18+，在 20261230.01 后执行。六项公共分类由管理员目录提供，继承系统管理权限和二级锁。
-- 仅物理删除 1903 用户字典管理菜单，不修改任何字典、用户偏好或其他菜单。
-- 迁移前停止菜单配置写入。发现定制授权或关联时整笔回滚，先核实并处理依赖再用 Flyway 重试。
-- 验证：旧 ID 和路径均不存在，系统管理、时迹分类和衣橱分类保持原配置。
SET LOCAL lock_timeout = '5s';
LOCK TABLE sys_menu, user_secondary_lock_menu, user_quick_nav, user_menu_hidden IN SHARE ROW EXCLUSIVE MODE;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM sys_menu m JOIN sys_menu p ON p.id = m.parent_id
        WHERE m.id = 1903 AND m.name = 'UserDictAdmin' AND m.path = '/system/user-dict'
          AND m.component = 'system/user-dict/index' AND m.is_deleted = 0
          AND p.id = 1900 AND p.path = '/system' AND p.is_deleted = 0
          AND m.roles = 'admin' AND p.roles = 'admin'
          AND (m.visible_clients & p.visible_clients) = p.visible_clients
          AND NOT (COALESCE(m.meta, '{}'::jsonb) ? 'requiredBindingPlatform')
    ) THEN
        RAISE EXCEPTION '用户字典管理或系统管理的配置不符合预期，请核实菜单身份和授权';
    END IF;

    IF EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = 1903 OR redirect = '/system/user-dict')
       OR EXISTS (SELECT 1 FROM user_secondary_lock_menu WHERE menu_id = 1903)
       OR EXISTS (SELECT 1 FROM user_quick_nav WHERE menu_id = 1903)
       OR EXISTS (SELECT 1 FROM user_menu_hidden WHERE menu_id = 1903) THEN
        RAISE EXCEPTION '用户字典管理仍有关联，请先核实子菜单、重定向、二级锁和个人偏好';
    END IF;

    DELETE FROM sys_menu WHERE id = 1903 AND path = '/system/user-dict';
END $$;
