-- 目的：更新纪念日、荣誉、阅读和观影的菜单图标，观影统一使用带播放键的屏幕。
-- 前置：PostgreSQL 18+，V20261220_08 后执行，先发布已收录这四款图标的 Web 和移动端。
-- 影响：仅替换有效菜单的已知旧图标并更新修改时间，保留颜色、其他元数据、权限和自定义图标。
-- 重跑：失败由事务回滚，修正后重试；已替换的图标不会再次匹配。
-- 验证：按路径核对四条菜单的 meta.icon，确认颜色、其他属性及相邻菜单未更改。

UPDATE sys_menu AS menu
SET meta = jsonb_set(menu.meta, '{icon}', to_jsonb(config.icon)),
    update_time = CURRENT_TIMESTAMP
FROM (VALUES
    ('/record/anniversary', ARRAY['mdi:calendar-heart'],                                'lucide:calendar-heart'),
    ('/my-hub/honor',       ARRAY['ph:trophy-duotone', 'mdi:trophy-outline'],          'ph:trophy-bold'),
    ('/record/read',        ARRAY['mdi:book-open-page-variant', 'lucide:book-open'],   'mdi:book-open-page-variant-outline'),
    ('/record/movie',       ARRAY['mdi:movie-open-play-outline', 'lucide:clapperboard'], 'svg:watch-display-play')
) AS config(path, old_icons, icon)
WHERE menu.path = config.path
  AND menu.is_deleted = 0
  AND (menu.meta ->> 'icon') = ANY(config.old_icons);
