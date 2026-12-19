-- 目的：财务概览使用圆环图，收支使用加减钱袋，账单导入使用带箭头的账单。
-- 前置：PostgreSQL 18+，沿用 V20261219_12 的 sys_menu 结构，两端已收录这四个图标。
-- 影响：仅更新四条有效财务菜单的旧图标、颜色及修改时间，保留银行卡、其他元数据和授权。
-- 重跑：失败由事务回滚，已替换或自定义图标不再匹配。
-- 验证：按路径核对 meta.icon、icon_color，并确认其他菜单属性和银行卡不变。

UPDATE sys_menu AS menu
SET meta = jsonb_set(menu.meta, '{icon}', to_jsonb(config.icon)),
    icon_color = config.color,
    update_time = CURRENT_TIMESTAMP
FROM (VALUES
    ('/finance/dashboard', 'mdi:chart-areaspline', 'tabler:chart-donut-filled', '#7961D6'),
    ('/finance/income',    'mdi:cash-plus',        'svg:finance-sack-plus',     '#CE900C'),
    ('/finance/expense',   'mdi:cash-minus',       'svg:finance-sack-minus',    '#E07148'),
    ('/finance/import',    'mdi:import',           'svg:finance-bill-in',       '#507FDC')
) AS config(path, old_icon, icon, color)
WHERE menu.path = config.path
  AND menu.is_deleted = 0
  AND menu.meta ->> 'icon' = config.old_icon;
