-- 目的：管理员分类统一从个人中心进入，移除系统管理的重复入口。
-- 前置：PostgreSQL 18+，已执行 V20261224_01。
-- 影响：保留授权路由、上下级菜单锁和快捷导航引用，只清理失效的个人隐藏偏好。
-- 重跑：Flyway 事务失败后整体回滚，排除异常后重试。
-- 执行：mvn -f tools/flyway/pom.xml compile flyway:migrate
-- 验证：核对三条路由的 hideInMenu、角色、父级和客户端配置，其他菜单偏好保持不变。
WITH moved AS (
  UPDATE sys_menu
  SET meta = COALESCE(meta, '{}'::jsonb) || '{"hideInMenu":true}'::jsonb,
      update_time = CURRENT_TIMESTAMP
  WHERE is_deleted = 0
    AND path IN ('/time/category-admin', '/system/user-dict', '/system/wardrobe-categories')
  RETURNING id
)
DELETE FROM user_menu_hidden AS hidden
USING moved
WHERE hidden.menu_id = moved.id;
