-- 目的：补全衣橱公共预设，标准初始化后为 13 个一级分类、140 个二级分类。
-- 前置：PostgreSQL 18+，已执行 V20261219_03。原有五个一级分类沿用 V20261110_02_011。
-- 影响：只插入缺失的公共分类，不改已有分类、个人数据或衣物引用，不恢复软删除项。
-- 重跑：按公共 ID 和同级名称去重。失败由 Flyway 事务整体回滚，核实冲突后重试。
-- 执行：mvn -f tools/flyway/pom.xml compile flyway:migrate flyway:validate。
-- 验证：核对公共父子路径、同级重名、既有分类与衣物引用，见 WardrobeCategoryMigrationIT。

-- 分类维护会先锁定层级。短暂阻止并发移动、删除或插入，普通查询不受影响。
SET LOCAL lock_timeout = '5s';
LOCK TABLE wardrobe_category IN EXCLUSIVE MODE;

-- 部分库已维护 6～8 及其子项。保留这些预设的原编号，其余新增项单独分配编号。
WITH roots (id, name, icon, sort_order) AS (
  VALUES
    (6, '套装', 'icon-park-outline:clothes-suit', 6),
    (7, '家居服', 'icon-park-outline:clothes-cardigan', 7),
    (8, '运动装', 'lucide-lab:jacket-sports', 8),
    (261219040000000900, '内衣', 'lucide-lab:shorts-boxer', 9),
    (261219040000001000, '袜子', 'lucide-lab:socks', 10),
    (261219040000001100, '包袋', 'lucide-lab:bag-hand', 11),
    (261219040000001200, '首饰', 'lucide:crown', 12),
    (261219040000001300, '特色服饰', 'lucide-lab:coat-hanger', 13)
)
INSERT INTO wardrobe_category (id, name, icon, parent_id, sort_order, user_id)
SELECT r.id, r.name, r.icon, NULL, r.sort_order, NULL
FROM roots r
WHERE NOT EXISTS (
  SELECT 1 FROM wardrobe_category c
  WHERE c.user_id IS NULL
    AND (c.id = r.id OR (c.parent_id IS NULL AND BTRIM(c.name) = r.name))
);

-- 通过公共一级分类的实际 ID 关联，避免把子项挂到改名、已移动或个人分类下。
-- 同名公共父级有歧义时不猜测归属。已有同级名称也检查软删除行，保留管理员的删除决定。
WITH children (id, parent_name, name, icon, sort_order) AS (
  VALUES
    (261219040000000104, '上衣', 'Polo衫', 'lucide-lab:shirt-folded-buttons', 4),
    (261219040000000105, '上衣', '打底衫', 'lucide-lab:shirt-long-sleeve', 5),
    (261219040000000106, '上衣', '背心', 'lucide-lab:vest', 6),
    (261219040000000107, '上衣', '吊带衫', 'lucide-lab:vest', 7),
    (261219040000000108, '上衣', '薄针织衫', 'lucide-lab:sweater', 8),
    (261219040000000109, '上衣', '套头毛衣', 'lucide-lab:sweater', 9),
    (261219040000000110, '上衣', '开衫', 'icon-park-outline:clothes-cardigan', 10),
    (261219040000000111, '上衣', '雪纺衫', 'lucide-lab:shirt-folded-buttons', 11),
    (261219040000000112, '上衣', '抹胸', 'lucide-lab:vest', 12),

    (261219040000000204, '下装', '短裤', 'lucide-lab:shorts', 4),
    (261219040000000205, '下装', '西裤', 'lucide-lab:trousers', 5),
    (261219040000000206, '下装', '卫裤', 'icon-park-outline:clothes-pants-sweat', 6),
    (261219040000000207, '下装', '工装裤', 'lucide-lab:trousers', 7),
    (261219040000000208, '下装', '打底裤', 'lucide-lab:trousers', 8),
    (261219040000000209, '下装', '阔腿裤', 'lucide-lab:trousers', 9),
    (261219040000000210, '下装', '背带裤', 'lucide-lab:trousers', 10),
    (261219040000000211, '下装', '裙裤', 'lucide-lab:skirt', 11),
    (261219040000000212, '下装', '九分裤', 'lucide-lab:trousers', 12),

    (261219040000000304, '鞋子', '休闲鞋', 'lucide-lab:sneaker', 4),
    (261219040000000305, '鞋子', '帆布鞋', 'lucide-lab:sneaker', 5),
    (261219040000000306, '鞋子', '乐福鞋', 'mdi:shoe-formal', 6),
    (261219040000000307, '鞋子', '平底鞋', 'mdi:shoe-formal', 7),
    (261219040000000308, '鞋子', '高跟鞋', 'lucide-lab:high-heel', 8),
    (261219040000000309, '鞋子', '凉鞋', 'icon-park-outline:sandals', 9),
    (261219040000000310, '鞋子', '靴子', 'icon-park-outline:boots', 10),
    (261219040000000311, '鞋子', '雨鞋', 'icon-park-outline:boots', 11),
    (261219040000000312, '鞋子', '登山鞋', 'icon-park-outline:boots', 12),
    (261219040000000313, '鞋子', '跑鞋', 'lucide-lab:sneaker', 13),
    (261219040000000314, '鞋子', '篮球鞋', 'lucide-lab:sneaker', 14),
    (261219040000000315, '鞋子', '板鞋', 'lucide-lab:sneaker', 15),

    (261219040000000404, '配饰', '腰带', 'lucide-lab:belt', 4),
    (261219040000000405, '配饰', '手套', 'icon-park-outline:clothes-gloves', 5),
    (261219040000000406, '配饰', '丝巾', 'lucide-lab:scarf', 6),
    (261219040000000407, '配饰', '披肩', 'lucide-lab:scarf', 7),
    (261219040000000408, '配饰', '领带', 'lucide-lab:tie', 8),
    (261219040000000409, '配饰', '领结', 'lucide-lab:tie', 9),
    (261219040000000410, '配饰', '眼镜', 'solar:glasses-line-duotone', 10),
    (261219040000000411, '配饰', '太阳镜', 'lucide-lab:glasses-sun', 11),
    (261219040000000412, '配饰', '发饰', 'lucide:sparkle', 12),

    (261219040000000504, '外套', '风衣', 'icon-park-outline:women-coat', 4),
    (261219040000000505, '外套', '西装外套', 'icon-park-outline:clothes-suit', 5),
    (261219040000000506, '外套', '棉服', 'lucide-lab:jacket', 6),
    (261219040000000507, '外套', '皮衣', 'lucide-lab:jacket', 7),
    (261219040000000508, '外套', '牛仔外套', 'lucide-lab:jacket', 8),
    (261219040000000509, '外套', '外穿马甲', 'lucide-lab:vest', 9),
    (261219040000000510, '外套', '防晒衣', 'lucide-lab:jacket-sports', 10),
    (261219040000000511, '外套', '冲锋衣', 'lucide-lab:jacket-sports', 11),
    (261219040000000512, '外套', '抓绒衣', 'lucide-lab:jacket', 12),
    (261219040000000513, '外套', '雨衣', 'icon-park-outline:women-coat', 13),

    (601, '套装', '连衣裙', 'lucide-lab:dress', 1),
    (261219040000000602, '套装', '连体裤', 'lucide-lab:trousers', 2),
    (261219040000000603, '套装', '连体衣', 'lucide-lab:coat-hanger', 3),
    (261219040000000604, '套装', '西装套装', 'icon-park-outline:clothes-suit', 4),
    (261219040000000605, '套装', '套裙', 'lucide-lab:skirt', 5),
    (261219040000000606, '套装', '休闲套装', 'lucide-lab:coat-hanger', 6),

    (701, '家居服', '睡衣', 'icon-park-outline:clothes-cardigan', 1),
    (261219040000000702, '家居服', '睡裤', 'icon-park-outline:clothes-pants-sweat', 2),
    (261219040000000703, '家居服', '睡裙', 'lucide-lab:dress', 3),
    (261219040000000704, '家居服', '睡袍', 'icon-park-outline:clothes-cardigan', 4),
    (261219040000000705, '家居服', '浴袍', 'lucide:bath', 5),
    (261219040000000706, '家居服', '家居上衣', 'icon-park-outline:clothes-cardigan', 6),
    (261219040000000707, '家居服', '家居裤', 'icon-park-outline:clothes-pants-sweat', 7),
    (261219040000000708, '家居服', '家居套装', 'icon-park-outline:clothes-cardigan', 8),

    (801, '运动装', '健身服', 'lucide-lab:vest', 1),
    (802, '运动装', '瑜伽服', 'lucide-lab:shirt-long-sleeve', 2),
    (803, '运动装', '跑步服', 'lucide-lab:jacket-sports', 3),
    (804, '运动装', '运动套装', 'lucide-lab:jacket-sports', 4),
    (261219040000000805, '运动装', '运动T恤', 'lucide-lab:shirt-t', 5),
    (261219040000000806, '运动装', '运动背心', 'lucide-lab:vest', 6),
    (261219040000000807, '运动装', '运动裤', 'icon-park-outline:clothes-pants-sweat', 7),
    (261219040000000808, '运动装', '运动短裤', 'lucide-lab:shorts', 8),
    (261219040000000809, '运动装', '运动外套', 'lucide-lab:jacket-sports', 9),
    (261219040000000810, '运动装', '球衣', 'lucide-lab:shirt-t', 10),
    (261219040000000811, '运动装', '骑行服', 'mdi:bike', 11),
    (261219040000000812, '运动装', '滑雪服', 'mdi:ski', 12),
    (261219040000000813, '运动装', '泳衣', 'mdi:swim', 13),
    (261219040000000814, '运动装', '泳裤', 'lucide-lab:shorts', 14),

    (261219040000000901, '内衣', '文胸', 'lucide-lab:vest', 1),
    (261219040000000902, '内衣', '内裤', 'lucide-lab:shorts-boxer', 2),
    (261219040000000903, '内衣', '运动内衣', 'lucide-lab:vest', 3),
    (261219040000000904, '内衣', '保暖内衣', 'lucide-lab:shirt-long-sleeve', 4),
    (261219040000000905, '内衣', '秋衣', 'lucide-lab:shirt-long-sleeve', 5),
    (261219040000000906, '内衣', '秋裤', 'lucide-lab:trousers', 6),
    (261219040000000907, '内衣', '塑身衣', 'lucide-lab:vest', 7),
    (261219040000000908, '内衣', '安全裤', 'lucide-lab:shorts-boxer', 8),
    (261219040000000909, '内衣', '衬裙', 'lucide-lab:skirt', 9),

    (261219040000001001, '袜子', '短袜', 'lucide-lab:socks', 1),
    (261219040000001002, '袜子', '中筒袜', 'lucide-lab:socks', 2),
    (261219040000001003, '袜子', '长筒袜', 'lucide-lab:socks', 3),
    (261219040000001004, '袜子', '船袜', 'lucide-lab:socks', 4),
    (261219040000001005, '袜子', '运动袜', 'lucide-lab:socks', 5),
    (261219040000001006, '袜子', '五指袜', 'lucide-lab:socks', 6),
    (261219040000001007, '袜子', '丝袜', 'lucide-lab:socks', 7),
    (261219040000001008, '袜子', '连裤袜', 'lucide-lab:socks', 8),
    (261219040000001009, '袜子', '打底袜', 'lucide-lab:socks', 9),

    (261219040000001101, '包袋', '双肩包', 'icon-park-outline:backpack', 1),
    (261219040000001102, '包袋', '单肩包', 'lucide-lab:bag-hand', 2),
    (261219040000001103, '包袋', '斜挎包', 'lucide-lab:bag-hand', 3),
    (261219040000001104, '包袋', '手提包', 'lucide-lab:bag-hand', 4),
    (261219040000001105, '包袋', '托特包', 'lucide:shopping-bag', 5),
    (261219040000001106, '包袋', '腰包', 'lucide-lab:bag-hand', 6),
    (261219040000001107, '包袋', '胸包', 'lucide-lab:bag-hand', 7),
    (261219040000001108, '包袋', '手拿包', 'lucide-lab:bag-hand', 8),
    (261219040000001109, '包袋', '公文包', 'lucide:briefcase', 9),
    (261219040000001110, '包袋', '钱包', 'mdi:wallet', 10),
    (261219040000001111, '包袋', '旅行包', 'lucide:briefcase', 11),
    (261219040000001112, '包袋', '运动包', 'icon-park-outline:backpack', 12),

    (261219040000001201, '首饰', '项链', 'lucide:heart', 1),
    (261219040000001202, '首饰', '耳环', 'lucide:sparkle', 2),
    (261219040000001203, '首饰', '耳钉', 'lucide:sparkle', 3),
    (261219040000001204, '首饰', '手链', 'lucide:heart', 4),
    (261219040000001205, '首饰', '手镯', 'lucide:circle', 5),
    (261219040000001206, '首饰', '戒指', 'lucide:circle', 6),
    (261219040000001207, '首饰', '吊坠', 'lucide:heart', 7),
    (261219040000001208, '首饰', '胸针', 'lucide:star', 8),
    (261219040000001209, '首饰', '脚链', 'lucide:sparkle', 9),

    (261219040000001301, '特色服饰', '汉服', 'lucide-lab:dress', 1),
    (261219040000001302, '特色服饰', '旗袍', 'lucide-lab:dress', 2),
    (261219040000001303, '特色服饰', '唐装', 'lucide-lab:shirt-folded-buttons', 3),
    (261219040000001304, '特色服饰', '礼服', 'lucide-lab:dress', 4),
    (261219040000001305, '特色服饰', '婚纱', 'lucide-lab:dress', 5),
    (261219040000001306, '特色服饰', '校服', 'icon-park-outline:clothes-suit', 6),
    (261219040000001307, '特色服饰', '工作服', 'lucide-lab:jacket', 7),
    (261219040000001308, '特色服饰', '舞蹈服', 'lucide-lab:dress', 8),
    (261219040000001309, '特色服饰', '演出服', 'lucide-lab:coat-hanger', 9)
), active_roots AS (
  SELECT BTRIM(name) AS name, MIN(id) AS id
  FROM wardrobe_category
  WHERE user_id IS NULL AND parent_id IS NULL AND is_deleted = 0
  GROUP BY BTRIM(name)
  HAVING COUNT(*) = 1
)
INSERT INTO wardrobe_category (id, name, icon, parent_id, sort_order, user_id)
SELECT s.id, s.name, s.icon, r.id, s.sort_order, NULL
FROM children s
JOIN active_roots r ON r.name = s.parent_name
WHERE NOT EXISTS (
  SELECT 1 FROM wardrobe_category c
  WHERE c.user_id IS NULL
    AND (c.id = s.id OR (c.parent_id = r.id AND LOWER(BTRIM(c.name)) = LOWER(s.name)))
);
