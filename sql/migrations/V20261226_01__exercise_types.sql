-- 目的：运动字典改为一级分组、二级可记录项目，补齐 12 组 81 项及搜索别名。
-- 前置：PostgreSQL 18+，已执行 V20261225_03，运动字典仍为单层。
-- 影响：原项就地归组，保留 ID、排序、开关、计量偏好和个人覆盖。不改运动记录、目标和其他字典。
-- 重跑：Flyway 单事务，预留 ID 冲突等错误全部回滚，排除冲突后重试。已成功的版本不再执行。
-- 执行：通过 tools/flyway 执行迁移。ExerciseTypeMigrationIT 验证空库、历史引用、覆盖、冲突及重跑。
LOCK TABLE user_dict_data IN SHARE ROW EXCLUSIVE MODE;

CREATE TEMP TABLE exercise_seed (
  id BIGINT PRIMARY KEY,
  parent_id BIGINT,
  sort_order INTEGER NOT NULL,
  label TEXT NOT NULL UNIQUE,
  icon TEXT NOT NULL,
  color TEXT,
  options JSONB
) ON COMMIT DROP;

INSERT INTO exercise_seed (id, parent_id, sort_order, label, icon, color) VALUES
  (261226010000000100, NULL, 10, '走跑与户外', 'mdi:hiking', '#1890ff'),
  (261226010000000200, NULL, 20, '骑行与有氧', 'mdi:bike', '#13c2c2'),
  (261226010000000300, NULL, 30, '球类与飞盘', 'mdi:basketball', '#fa8c16'),
  (261226010000000400, NULL, 40, '操课与舞蹈', 'mdi:human-handsup', '#eb2f96'),
  (261226010000000500, NULL, 50, '传统健身与舒展', 'mdi:yoga', '#722ed1'),
  (261226010000000600, NULL, 60, '全身训练', 'mdi:weight-lifter', '#f5222d'),
  (261226010000000700, NULL, 70, '胸部训练', 'svg:push-up', '#2f54eb'),
  (261226010000000800, NULL, 80, '背部训练', 'svg:pull-up', '#1890ff'),
  (261226010000000900, NULL, 90, '肩臂训练', 'mdi:arm-flex', '#fa8c16'),
  (261226010000001000, NULL, 100, '腿臀训练', 'svg:leg-press', '#52c41a'),
  (261226010000001100, NULL, 110, '腹部与核心', 'svg:plank', '#13c2c2'),
  (261226010000001200, NULL, 120, '其他运动', 'mdi:star', '#722ed1');

INSERT INTO exercise_seed (id, parent_id, sort_order, label, icon, options) VALUES
  (261226010000000101, 261226010000000100, 10, '散步', 'mdi:shoe-sneaker', '{"aliases": ["遛弯"]}'),
  (261226010000000102, 261226010000000100, 20, '健走', 'mdi:shoe-sneaker', '{"aliases": ["快走", "快步走"], "measureInMinutes": true}'),
  (261226010000000103, 261226010000000100, 30, '跑步', 'mdi:run', '{"aliases": ["Running"]}'),
  (261226010000000104, 261226010000000100, 40, '徒步', 'mdi:hiking', '{"aliases": ["徒步旅行"], "measureInMinutes": true}'),
  (261226010000000105, 261226010000000100, 50, '爬楼梯', 'svg:uphill-walk', '{"aliases": ["爬楼", "上楼梯"], "measureInMinutes": true}'),
  (261226010000000106, 261226010000000100, 60, '爬坡', 'svg:uphill-walk', '{"aliases": ["上坡走"]}'),
  (261226010000000107, 261226010000000100, 70, '登山', 'mdi:hiking', '{"aliases": ["爬山"]}'),
  (261226010000000108, 261226010000000100, 80, '攀岩', 'mdi:hiking', '{"measureInMinutes": true}'),
  (261226010000000201, 261226010000000200, 10, '骑行', 'mdi:bike', '{"aliases": ["骑车", "自行车"]}'),
  (261226010000000202, 261226010000000200, 20, '动感单车', 'mdi:bike', '{"aliases": ["Spinning"], "measureInMinutes": true}'),
  (261226010000000203, 261226010000000200, 30, '游泳', 'mdi:swim', '{"aliases": ["游水"]}'),
  (261226010000000204, 261226010000000200, 40, '跳绳', 'mdi:jump-rope', '{"aliases": ["绳跳"]}'),
  (261226010000000205, 261226010000000200, 50, '椭圆机', 'svg:elliptical-trainer', '{"aliases": ["椭圆训练机"]}'),
  (261226010000000206, 261226010000000200, 60, '划船机', 'svg:seated-row', '{"aliases": ["划船器", "室内划船"], "measureInMinutes": true}'),
  (261226010000000301, 261226010000000300, 10, '羽毛球', 'mdi:badminton', '{"aliases": ["打羽毛球"]}'),
  (261226010000000302, 261226010000000300, 20, '乒乓球', 'mdi:table-tennis', '{"aliases": ["乒乓"]}'),
  (261226010000000303, 261226010000000300, 30, '网球', 'mdi:tennis', NULL),
  (261226010000000304, 261226010000000300, 40, '篮球', 'mdi:basketball', '{"aliases": ["打篮球"]}'),
  (261226010000000305, 261226010000000300, 50, '足球', 'mdi:soccer', '{"aliases": ["踢足球"]}'),
  (261226010000000306, 261226010000000300, 60, '排球', 'mdi:volleyball', NULL),
  (261226010000000307, 261226010000000300, 70, '匹克球', 'mdi:tennis', '{"aliases": ["Pickleball"], "measureInMinutes": true}'),
  (261226010000000308, 261226010000000300, 80, '台球', 'mdi:target', '{"aliases": ["桌球", "撞球"], "measureInMinutes": true}'),
  (261226010000000309, 261226010000000300, 90, '飞盘', 'mdi:target', '{"aliases": ["掷飞盘"], "measureInMinutes": true}'),
  (261226010000000401, 261226010000000400, 10, '健身操', 'mdi:human-handsup', '{"aliases": ["有氧操", "跳操"], "measureInMinutes": true}'),
  (261226010000000402, 261226010000000400, 20, '高强度间歇训练', 'mdi:lightning-bolt', '{"aliases": ["HIIT", "高强度间歇运动"], "measureInMinutes": true}'),
  (261226010000000403, 261226010000000400, 30, '舞蹈', 'mdi:human-handsup', '{"aliases": ["跳舞"], "measureInMinutes": true}'),
  (261226010000000404, 261226010000000400, 40, '广场舞', 'mdi:human-handsup', '{"measureInMinutes": true}'),
  (261226010000000501, 261226010000000500, 10, '瑜伽', 'mdi:yoga', '{"aliases": ["Yoga"]}'),
  (261226010000000502, 261226010000000500, 20, '普拉提', 'mdi:yoga', '{"aliases": ["Pilates"], "measureInMinutes": true}'),
  (261226010000000503, 261226010000000500, 30, '八段锦', 'mdi:yoga', '{"aliases": ["健身气功八段锦"], "measureInMinutes": true}'),
  (261226010000000504, 261226010000000500, 40, '太极拳', 'mdi:yoga', '{"aliases": ["太极"], "measureInMinutes": true}'),
  (261226010000000505, 261226010000000500, 50, '热身', 'mdi:yoga', '{"aliases": ["热身运动"]}'),
  (261226010000000506, 261226010000000500, 60, '拉伸', 'mdi:human-handsup', '{"aliases": ["伸展", "伸展运动"]}'),
  (261226010000000507, 261226010000000500, 70, '整理放松', 'mdi:human-handsup', '{"aliases": ["冷身", "放松运动"], "measureInMinutes": true}'),
  (261226010000000601, 261226010000000600, 10, '力量训练', 'mdi:weight-lifter', '{"aliases": ["抗阻训练", "重训"], "measureInMinutes": true}'),
  (261226010000000602, 261226010000000600, 20, '开合跳', 'mdi:human-handsup', '{"aliases": ["跳跃开合", "Jumping Jack"]}'),
  (261226010000000603, 261226010000000600, 30, '波比跳', 'mdi:fire', '{"aliases": ["波比", "立卧撑跳", "Burpee"]}'),
  (261226010000000604, 261226010000000600, 40, '高抬腿', 'mdi:run', '{"aliases": ["原地高抬腿"]}'),
  (261226010000000605, 261226010000000600, 50, '登山跑', 'mdi:run', '{"aliases": ["登山者", "俯撑登山", "Mountain Climbers"]}'),
  (261226010000000701, 261226010000000700, 10, '俯卧撑', 'svg:push-up', '{"aliases": ["伏地挺身"]}'),
  (261226010000000702, 261226010000000700, 20, '杠铃卧推', 'svg:bench-press', '{"aliases": ["卧推", "杠铃平板卧推", "平板杠铃卧推"]}'),
  (261226010000000703, 261226010000000700, 30, '哑铃卧推', 'mdi:dumbbell', '{"aliases": ["哑铃平板卧推", "平板哑铃卧推"]}'),
  (261226010000000704, 261226010000000700, 40, '蝴蝶机夹胸', 'svg:pec-deck', '{"aliases": ["蝴蝶夹胸"]}'),
  (261226010000000705, 261226010000000700, 50, '双杠臂屈伸', 'mdi:arm-flex', '{"aliases": ["双杠撑体"]}'),
  (261226010000000801, 261226010000000800, 10, '正握引体向上', 'svg:pull-up', '{"aliases": ["引体向上", "正手引体向上", "Pull-up"]}'),
  (261226010000000802, 261226010000000800, 20, '反握引体向上', 'svg:chin-up', '{"aliases": ["反手引体向上", "Chin-up"]}'),
  (261226010000000803, 261226010000000800, 30, '直臂下压', 'svg:pull-up', '{"aliases": ["直臂下拉", "绳索直臂下拉"]}'),
  (261226010000000804, 261226010000000800, 40, '高位下拉', 'svg:lat-pulldown', '{"aliases": ["高拉背"]}'),
  (261226010000000805, 261226010000000800, 50, '坐姿划船', 'svg:seated-row', '{"aliases": ["坐姿绳索划船"]}'),
  (261226010000000806, 261226010000000800, 60, '杠铃划船', 'svg:seated-row', '{"aliases": ["杠铃俯身划船", "俯身杠铃划船"]}'),
  (261226010000000807, 261226010000000800, 70, '哑铃划船', 'mdi:dumbbell', '{"aliases": ["俯身哑铃划船"]}'),
  (261226010000000901, 261226010000000900, 10, '哑铃推举', 'svg:dumbbell-shoulder-press', '{"aliases": ["哑铃肩推", "哑铃推肩"]}'),
  (261226010000000902, 261226010000000900, 20, '哑铃侧平举', 'svg:dumbbell-lateral-raise', '{"aliases": ["哑铃侧举"]}'),
  (261226010000000903, 261226010000000900, 30, '绳索面拉', 'svg:cable-face-pull', '{"aliases": ["面拉"]}'),
  (261226010000000904, 261226010000000900, 40, '杠铃弯举', 'svg:barbell-curl', '{"aliases": ["杠铃二头弯举"]}'),
  (261226010000000905, 261226010000000900, 50, '哑铃弯举', 'mdi:dumbbell', '{"aliases": ["哑铃二头弯举"]}'),
  (261226010000000906, 261226010000000900, 60, '绳索下压', 'svg:cable-triceps-pushdown', '{"aliases": ["绳索三头下压", "肱三头肌下压"]}'),
  (261226010000001001, 261226010000001000, 10, '深蹲', 'svg:leg-press', '{"aliases": ["蹲起"]}'),
  (261226010000001002, 261226010000001000, 20, '弓步蹲', 'svg:leg-press', '{"aliases": ["箭步蹲", "弓箭步", "Lunge"]}'),
  (261226010000001003, 261226010000001000, 30, '马步', 'svg:leg-press', '{"aliases": ["扎马步"]}'),
  (261226010000001004, 261226010000001000, 40, '靠墙静蹲', 'svg:leg-press', '{"aliases": ["靠墙蹲", "靠墙坐"]}'),
  (261226010000001005, 261226010000001000, 50, '腿举', 'svg:leg-press', '{"aliases": ["倒蹬", "腿推"]}'),
  (261226010000001006, 261226010000001000, 60, '腿屈伸', 'svg:leg-extension', '{"aliases": ["坐姿腿屈伸"]}'),
  (261226010000001007, 261226010000001000, 70, '腿弯举', 'svg:leg-curl', '{"aliases": ["腿后弯举"]}'),
  (261226010000001008, 261226010000001000, 80, '传统硬拉', 'mdi:weight-lifter', '{"aliases": ["硬拉", "常规硬拉", "杠铃硬拉"]}'),
  (261226010000001009, 261226010000001000, 90, '罗马尼亚硬拉', 'svg:romanian-deadlift', '{"aliases": ["罗马尼亚式硬拉", "RDL"]}'),
  (261226010000001010, 261226010000001000, 100, '臀推', 'svg:hip-thrust', '{"aliases": ["髋推", "臀冲"]}'),
  (261226010000001011, 261226010000001000, 110, '臀桥', 'svg:hip-thrust', '{"aliases": ["臀部桥式"]}'),
  (261226010000001012, 261226010000001000, 120, '提踵', 'mdi:shoe-sneaker', '{"aliases": ["提踵训练"]}'),
  (261226010000001101, 261226010000001100, 10, '核心训练', 'svg:plank', '{"aliases": ["核心力量训练"], "measureInMinutes": true}'),
  (261226010000001102, 261226010000001100, 20, '平板支撑', 'svg:plank', '{"aliases": ["平板撑", "Plank"]}'),
  (261226010000001103, 261226010000001100, 30, '健腹轮', 'svg:ab-wheel', '{"aliases": ["腹肌轮", "腹肌滚轮"]}'),
  (261226010000001104, 261226010000001100, 40, '仰卧起坐', 'svg:sit-up', '{"aliases": ["仰卧坐起"]}'),
  (261226010000001105, 261226010000001100, 50, '卷腹', 'svg:sit-up', '{"aliases": ["仰卧卷腹"]}'),
  (261226010000001106, 261226010000001100, 60, '反向屈腿卷腹', 'svg:reverse-crunch', '{"aliases": ["反向卷腹", "反卷腹"]}'),
  (261226010000001107, 261226010000001100, 70, '俄罗斯转体', 'svg:sit-up', '{"aliases": ["俄式转体"]}'),
  (261226010000001108, 261226010000001100, 80, '仰卧举腿', 'svg:reverse-crunch', '{"aliases": ["仰卧抬腿"]}'),
  (261226010000001201, 261226010000001200, 10, '拳击', 'mdi:boxing-glove', '{"aliases": ["Boxing"], "measureInMinutes": true}'),
  (261226010000001202, 261226010000001200, 20, '轮滑', 'mdi:roller-skate', '{"aliases": ["溜旱冰", "旱冰"], "measureInMinutes": true}'),
  (261226010000001203, 261226010000001200, 30, '滑板', 'mdi:skateboarding', '{"measureInMinutes": true}'),
  (261226010000001204, 261226010000001200, 40, '其他', 'mdi:star', '{"aliases": ["其他运动"]}');

-- 旧库中公共项和用户原创项都可被历史记录直接引用，不合并同名项。
-- 个人覆盖行的 parent_id 必须保持空，读取时从公共项继承。未知名称归入「其他运动」。
UPDATE user_dict_data AS d
SET parent_id = COALESCE((
      SELECT s.parent_id FROM exercise_seed s
      WHERE s.parent_id IS NOT NULL AND s.label = BTRIM(d.dict_label)
    ), (SELECT id FROM exercise_seed WHERE label = '其他运动')),
    update_time = CURRENT_TIMESTAMP
WHERE d.dict_type = 'exercise_type' AND d.template_id IS NULL
  AND d.parent_id IS NULL AND d.is_deleted = 0;

-- 只给既有公共运动补充尚未设置的搜索别名，保留其他配置（包括显式关闭的分钟计量）。
UPDATE user_dict_data AS d
SET extra_data = COALESCE(d.extra_data, '{}'::JSONB) || JSONB_BUILD_OBJECT('aliases', s.options -> 'aliases')
FROM exercise_seed s
WHERE d.dict_type = 'exercise_type' AND d.user_id IS NULL AND d.template_id IS NULL AND d.is_deleted = 0
  AND d.parent_id = s.parent_id AND BTRIM(d.dict_label) = s.label
  AND s.options -> 'aliases' IS NOT NULL AND d.extra_data -> 'aliases' IS NULL
  AND (d.extra_data IS NULL OR JSONB_TYPEOF(d.extra_data) = 'object');

-- 原先不存在一级分组。只补缺失的公共项目，停用、软删除均不恢复，私人同名项不影响公共项目。
INSERT INTO user_dict_data (id, parent_id, dict_type, dict_label, dict_value, sort_order, icon, color, extra_data)
SELECT s.id, s.parent_id, 'exercise_type', s.label, 'exercise_' || s.id, s.sort_order,
       s.icon, COALESCE(s.color, parent.color), s.options
FROM exercise_seed s
LEFT JOIN exercise_seed parent ON parent.id = s.parent_id
WHERE s.parent_id IS NULL OR NOT EXISTS (
  SELECT 1 FROM user_dict_data d
  WHERE d.dict_type = 'exercise_type' AND d.user_id IS NULL AND d.template_id IS NULL
    AND BTRIM(d.dict_label) = s.label
)
ORDER BY s.id;
