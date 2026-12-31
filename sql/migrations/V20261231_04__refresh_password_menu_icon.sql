-- PostgreSQL 18+，在 V20261231_03 后执行。先发布已收录 tabler:lock-password 的 Web 和移动端。
-- 只替换密码菜单的初始钥匙或旧挂锁，保留颜色、其他自定义图标、权限及其余元数据。
-- 失败时由 Flyway 回滚，修正后重试。已替换的菜单不会再次匹配。
-- 验证 /record/password 的 meta.icon 为 tabler:lock-password，原 icon_color 不变。
UPDATE sys_menu
SET meta = jsonb_set(meta, '{icon}', '"tabler:lock-password"'),
    update_time = CURRENT_TIMESTAMP
WHERE path = '/record/password'
  AND is_deleted = 0
  AND meta ->> 'icon' IN ('ant-design:key-outlined', 'ant-design:lock-outlined');
