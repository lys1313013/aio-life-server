-- 目的：只更新 5 个运动分组和 37 个运动项目的公共预设图标。
-- 前置：PostgreSQL 18+，已执行 V20261231_05；先发布包含新图标的 Web 和移动端。
-- 影响：仅写 user_dict_data.icon。保留个人配置、自建项目、软删除行及其他自定义图标。
-- 重跑：Flyway 单事务，失败回滚后排除原因重试。已更新的图标不再匹配。
-- 执行：通过 tools/flyway 迁移。ExerciseCategoryIconMigrationIT 核对新旧库、同名项和非图标字段。
-- V20261226_01 为分组分配固定 ID，但旧项目保留原 ID。直臂下压和深蹲各有两种原始取值。
WITH changes (group_id, is_group, label, old_icons, new_icon) AS (
  VALUES
    (261226010000000100, FALSE, '健走', ARRAY['mdi:shoe-sneaker'], 'svg:exercise-brisk-walk'),
    (261226010000000100, FALSE, '攀岩', ARRAY['mdi:hiking'], 'svg:exercise-climbing'),
    (261226010000000100, FALSE, '爬坡', ARRAY['svg:uphill-walk'], 'svg:exercise-uphill-walk'),
    (261226010000000200, FALSE, '动感单车', ARRAY['mdi:bike'], 'svg:exercise-spin-bike'),
    (261226010000000200, FALSE, '划船机', ARRAY['svg:seated-row'], 'svg:exercise-rowing-machine'),
    (261226010000000200, FALSE, '椭圆机', ARRAY['svg:elliptical-trainer'], 'svg:exercise-elliptical'),
    (261226010000000300, FALSE, '匹克球', ARRAY['mdi:tennis'], 'svg:exercise-pickleball'),
    (261226010000000300, FALSE, '台球', ARRAY['mdi:target'], 'mdi:billiards'),
    (261226010000000300, FALSE, '飞盘', ARRAY['mdi:target'], 'svg:exercise-flying-disc'),
    (261226010000000400, FALSE, '广场舞', ARRAY['mdi:human-handsup'], 'svg:exercise-fan-dance'),
    (261226010000000500, FALSE, '普拉提', ARRAY['mdi:yoga'], 'svg:exercise-pilates'),
    (261226010000000500, FALSE, '八段锦', ARRAY['mdi:yoga'], 'svg:exercise-baduanjin'),
    (261226010000000500, FALSE, '太极拳', ARRAY['mdi:yoga'], 'svg:exercise-tai-chi'),
    (261226010000000500, FALSE, '拉伸', ARRAY['mdi:human-handsup'], 'svg:exercise-side-stretch'),
    (261226010000000600, FALSE, '开合跳', ARRAY['mdi:human-handsup'], 'svg:exercise-jumping-jack'),
    (261226010000000600, FALSE, '波比跳', ARRAY['mdi:fire'], 'svg:exercise-burpee'),
    (261226010000000600, FALSE, '高抬腿', ARRAY['mdi:run'], 'svg:exercise-high-knees'),
    (261226010000000600, FALSE, '登山跑', ARRAY['mdi:run'], 'svg:exercise-mountain-climber'),
    (261226010000000700, TRUE, '胸部训练', ARRAY['svg:push-up'], 'svg:exercise-chest'),
    (261226010000000700, FALSE, '哑铃卧推', ARRAY['mdi:dumbbell'], 'svg:exercise-dumbbell-bench-press'),
    (261226010000000700, FALSE, '双杠臂屈伸', ARRAY['mdi:arm-flex'], 'svg:exercise-parallel-bar-dip'),
    (261226010000000800, TRUE, '背部训练', ARRAY['svg:pull-up'], 'svg:exercise-back'),
    (261226010000000800, FALSE, '杠铃划船', ARRAY['svg:seated-row'], 'svg:exercise-barbell-row'),
    (261226010000000800, FALSE, '哑铃划船', ARRAY['mdi:dumbbell'], 'svg:exercise-dumbbell-row'),
    (261226010000000800, FALSE, '直臂下压', ARRAY['svg:pull-up', ''], 'svg:exercise-straight-arm-pulldown'),
    (261226010000000800, FALSE, '高位下拉', ARRAY['svg:lat-pulldown'], 'svg:exercise-lat-pulldown'),
    (261226010000000800, FALSE, '坐姿划船', ARRAY['svg:seated-row'], 'svg:exercise-seated-row'),
    (261226010000000900, TRUE, '肩臂训练', ARRAY['mdi:arm-flex'], 'svg:exercise-flexed-arm'),
    (261226010000000900, FALSE, '绳索面拉', ARRAY['svg:cable-face-pull'], 'svg:exercise-cable-face-pull'),
    (261226010000000900, FALSE, '绳索下压', ARRAY['svg:cable-triceps-pushdown'], 'svg:exercise-triceps-pushdown'),
    (261226010000001000, TRUE, '腿臀训练', ARRAY['svg:leg-press'], 'svg:exercise-legs'),
    (261226010000001000, FALSE, '弓步蹲', ARRAY['svg:leg-press'], 'svg:exercise-lunge'),
    (261226010000001000, FALSE, '靠墙静蹲', ARRAY['svg:leg-press'], 'svg:exercise-wall-sit'),
    (261226010000001000, FALSE, '传统硬拉', ARRAY['mdi:weight-lifter'], 'svg:exercise-deadlift'),
    (261226010000001000, FALSE, '深蹲', ARRAY['svg:leg-press', 'hugeicons:workout-squats'], 'svg:exercise-squat'),
    (261226010000001000, FALSE, '臀桥', ARRAY['svg:hip-thrust'], 'svg:exercise-glute-bridge'),
    (261226010000001000, FALSE, '提踵', ARRAY['mdi:shoe-sneaker'], 'svg:exercise-calf-raise'),
    (261226010000001000, FALSE, '腿举', ARRAY['svg:leg-press'], 'svg:exercise-leg-press'),
    (261226010000001000, FALSE, '腿屈伸', ARRAY['svg:leg-extension'], 'svg:exercise-leg-extension'),
    (261226010000001000, FALSE, '腿弯举', ARRAY['svg:leg-curl'], 'svg:exercise-leg-curl'),
    (261226010000001100, TRUE, '腹部与核心', ARRAY['svg:plank'], 'svg:exercise-abs'),
    (261226010000001200, FALSE, '拳击', ARRAY['mdi:boxing-glove'], 'svg:exercise-boxing-glove')
),
candidates AS (
  SELECT d.id, c.old_icons, c.new_icon,
    COUNT(*) OVER (PARTITION BY c.group_id, c.label) AS matches
  FROM changes c
  JOIN user_dict_data g ON g.id = c.group_id
    AND g.dict_type = 'exercise_type' AND g.parent_id IS NULL
    AND g.user_id IS NULL AND g.template_id IS NULL AND g.is_deleted = 0
  JOIN user_dict_data d ON d.dict_type = g.dict_type AND d.dict_label = c.label
    AND d.user_id IS NULL AND d.template_id IS NULL AND d.is_deleted = 0
    AND ((c.is_group AND d.id = g.id) OR (NOT c.is_group AND d.parent_id = g.id))
)
UPDATE user_dict_data AS d
SET icon = c.new_icon
FROM candidates c
WHERE d.id = c.id AND c.matches = 1
  AND COALESCE(d.icon, '') = ANY(c.old_icons);
