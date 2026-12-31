-- PostgreSQL 18+，在 20261231.04 后暂停菜单、锁和偏好写入，配合前后端同步升级。
-- 七个固定功能不再使用独立菜单。删除对应个人锁（含有效锁）、快捷项和隐藏偏好。
-- 保留分类管理、系统管理和数据查询目录及其锁，不修改消息、密钥、分类等业务数据。
-- Flyway 事务执行。身份或引用冲突时整笔回滚，核实后重试。验证七个 ID 在四张表中均无记录。
SET LOCAL lock_timeout = '5s';
LOCK TABLE sys_menu, user_secondary_lock_menu, user_quick_nav, user_menu_hidden IN SHARE ROW EXCLUSIVE MODE;

DO $$
DECLARE
    ids bigint[];
    paths text[];
BEGIN
    -- 已有库中重建过的菜单可能使用新的长 ID。核实业务身份后，只清理实际 ID 对应的引用。
    SELECT array_agg(id), array_agg(DISTINCT path) INTO ids, paths
    FROM sys_menu
    WHERE is_deleted = 0 AND (path, name, component) IN (
        ('/mcp/tools', 'mcpTools', 'mcp/tools/index'),
        ('/mcp/api-keys', 'mcpApiKeys', 'mcp/api-keys/index'),
        ('/message', 'Message', 'message/index'),
        ('/time/my-categories', 'CategoryConfig', 'time/time-tracker/category-config/index'),
        ('/my-hub/exercise/category-config', 'exerciseCategoryConfig', 'my-hub/exercise/category-config/index'),
        ('/time/category-admin', 'TimeTrackerCategoryAdmin', 'time/time-tracker/admin/index'),
        ('/system/wardrobe-categories', 'WardrobeCategoryAdmin', 'system/wardrobe-categories/index')
    );
    IF cardinality(ids) IS DISTINCT FROM 7 OR cardinality(paths) IS DISTINCT FROM 7
       OR EXISTS (SELECT 1 FROM sys_menu WHERE path = ANY(paths) AND NOT (id = ANY(ids)))
       OR (SELECT count(*) FROM sys_menu WHERE is_deleted = 0
           AND (id, path) IN ((2201, '/profile/category-management'), (1900, '/system'))) <> 2 THEN
        RAISE EXCEPTION '请核实七个固定菜单的路径、名称、组件及保留的分类管理、系统管理目录';
    END IF;
    IF EXISTS (SELECT 1 FROM sys_menu WHERE parent_id = ANY(ids)) THEN
        RAISE EXCEPTION '固定菜单下仍有子菜单，请先调整父级';
    END IF;

    -- 查询分组不再包含个人入口，保留自定义名称。原来指向固定项时让路由选首个查询页。
    UPDATE sys_menu
    SET meta = CASE WHEN meta->>'title' = 'AI 接入'
                    THEN jsonb_set(meta, '{title}', '"数据查询"') ELSE meta END,
        redirect = CASE WHEN redirect = ANY(paths) THEN NULL ELSE redirect END,
        update_time = CURRENT_TIMESTAMP
    WHERE path = '/ai' AND is_deleted = 0 AND (meta->>'title' = 'AI 接入' OR redirect = ANY(paths));
    IF EXISTS (SELECT 1 FROM sys_menu WHERE redirect = ANY(paths) AND NOT (id = ANY(ids))) THEN
        RAISE EXCEPTION '其他菜单仍重定向到固定入口，请先核实';
    END IF;

    DELETE FROM user_secondary_lock_menu WHERE menu_id = ANY(ids);
    DELETE FROM user_quick_nav WHERE menu_id = ANY(ids);
    DELETE FROM user_menu_hidden WHERE menu_id = ANY(ids);
    DELETE FROM sys_menu WHERE id = ANY(ids);
END $$;
