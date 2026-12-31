-- 目的：会员平台并入分类管理（管理员），继承系统管理目录的权限和二级锁。
-- 前置：PostgreSQL 18+，已执行 20261231.01，暂停菜单与个人菜单配置写入。
-- 影响：物理删除菜单 1911 及其失效的快捷导航、隐藏偏好，不修改平台、订阅和其他菜单。
-- 执行与重跑：通过 Flyway 执行一次，定制权限、子菜单、重定向或独立锁冲突时回滚，核实后重试。
-- 验证：原菜单和个人入口引用均不存在，系统管理与其他菜单保持原配置。
SET LOCAL lock_timeout = '5s';
LOCK TABLE sys_menu, user_secondary_lock_menu, user_quick_nav, user_menu_hidden IN SHARE ROW EXCLUSIVE MODE;

DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM sys_menu m JOIN sys_menu p ON p.id = m.parent_id
    WHERE m.id = 1911 AND m.name = 'MembershipProviderAdmin' AND m.path = '/system/membership-providers'
      AND m.component = 'system/membership-providers/index' AND m.is_deleted = 0
      AND p.id = 1900 AND p.path = '/system' AND p.is_deleted = 0
      AND m.roles = 'admin' AND p.roles = 'admin'
      AND (m.visible_clients & p.visible_clients) = p.visible_clients
      AND NOT (COALESCE(m.meta, '{}'::JSONB) ? 'requiredBindingPlatform')
  ) THEN
    RAISE EXCEPTION '会员平台或系统管理配置不符合预期，请核实菜单身份和授权';
  END IF;

  IF EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = 1911 OR redirect = '/system/membership-providers')
     OR EXISTS (SELECT 1 FROM user_secondary_lock_menu WHERE menu_id = 1911 AND is_deleted = 0) THEN
    RAISE EXCEPTION '会员平台仍有子菜单、重定向或独立二级锁，请先核实关联';
  END IF;

  DELETE FROM user_quick_nav WHERE menu_id = 1911;
  DELETE FROM user_menu_hidden WHERE menu_id = 1911;
  DELETE FROM sys_menu WHERE id = 1911 AND path = '/system/membership-providers';
END $$;
