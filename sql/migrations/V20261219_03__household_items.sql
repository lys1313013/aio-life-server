-- 目的：为用户字典增加可选父级，建立生活用品、分类预设和双端菜单。
-- 前置：PostgreSQL 18+，已执行 V20261219_02。
-- 影响：既有字典保持一级，个人覆盖继承公共层级，不回填个人记录。
-- 重跑：Flyway 事务执行，失败回滚，排除冲突后重试。
-- 验证：检查既有字典、二级预设、物品菜单及单图唯一性。
ALTER TABLE user_dict_data ADD COLUMN parent_id BIGINT;
COMMENT ON COLUMN user_dict_data.parent_id IS '父分类 ID，一级和继承公共层级的覆盖记录为空';
ALTER TABLE user_dict_data ADD CONSTRAINT ck_user_dict_data_parent
  CHECK (parent_id IS NULL OR (parent_id > 0 AND parent_id <> id AND template_id IS NULL));
COMMENT ON CONSTRAINT ck_user_dict_data_parent ON user_dict_data IS '父级须为其他分类，覆盖项继承公共分类层级';
CREATE INDEX idx_user_dict_data_parent ON user_dict_data (parent_id, sort_order, id)
  WHERE parent_id IS NOT NULL AND is_deleted = 0;
COMMENT ON INDEX idx_user_dict_data_parent IS '查询有效子分类及同级排序';

CREATE TABLE household_item (
  id BIGINT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  type_id BIGINT,
  name VARCHAR(100) NOT NULL,
  brand VARCHAR(100),
  spec VARCHAR(255),
  color VARCHAR(50),
  purchase_date DATE,
  purchase_price NUMERIC(10,2),
  purchase_place VARCHAR(255),
  start_date DATE,
  end_date DATE,
  expiry_date DATE,
  after_open_months INTEGER,
  replacement_days INTEGER,
  location VARCHAR(100),
  status SMALLINT NOT NULL,
  remark VARCHAR(500),
  create_user BIGINT,
  create_time TIMESTAMP(0) WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_user BIGINT,
  update_time TIMESTAMP(0) WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  is_deleted SMALLINT NOT NULL DEFAULT 0,
  CONSTRAINT ck_household_item_name CHECK (BTRIM(name) <> ''),
  CONSTRAINT ck_household_item_status CHECK (status BETWEEN 0 AND 3),
  CONSTRAINT ck_household_item_deleted CHECK (is_deleted IN (0, 1)),
  CONSTRAINT ck_household_item_price CHECK (purchase_price >= 0),
  CONSTRAINT ck_household_item_period CHECK (after_open_months > 0 AND replacement_days > 0),
  CONSTRAINT ck_household_item_dates CHECK (end_date >= start_date)
);
COMMENT ON TABLE household_item IS '生活用品表，每件独立记录使用周期';
COMMENT ON COLUMN household_item.id IS '用品 ID，由应用生成雪花 ID';
COMMENT ON COLUMN household_item.user_id IS '所属用户 ID';
COMMENT ON COLUMN household_item.type_id IS '用户字典 household_type 分类 ID，未分类为空';
COMMENT ON COLUMN household_item.name IS '用品名称';
COMMENT ON COLUMN household_item.brand IS '品牌，未填写为空';
COMMENT ON COLUMN household_item.spec IS '规格，未填写为空';
COMMENT ON COLUMN household_item.color IS '颜色或色号，未填写为空';
COMMENT ON COLUMN household_item.purchase_date IS '购买日期，未知为空';
COMMENT ON COLUMN household_item.purchase_price IS '单件购买价，单位元，免费为零，未知为空';
COMMENT ON COLUMN household_item.purchase_place IS '购买地点，未填写为空';
COMMENT ON COLUMN household_item.start_date IS '开始使用或开封日期，未记录为空';
COMMENT ON COLUMN household_item.end_date IS '结束使用日期，未记录为空';
COMMENT ON COLUMN household_item.expiry_date IS '包装标注的到期日期，未知为空';
COMMENT ON COLUMN household_item.after_open_months IS '开封后有效月数，未记录为空';
COMMENT ON COLUMN household_item.replacement_days IS '建议更换天数，未记录为空';
COMMENT ON COLUMN household_item.location IS '存放位置，未填写为空';
COMMENT ON COLUMN household_item.status IS '状态，0 未使用、1 使用中、2 已用完、3 已丢弃';
COMMENT ON COLUMN household_item.remark IS '备注，未填写为空';
COMMENT ON COLUMN household_item.create_user IS '创建人 ID';
COMMENT ON COLUMN household_item.create_time IS '创建时间';
COMMENT ON COLUMN household_item.update_user IS '更新人 ID';
COMMENT ON COLUMN household_item.update_time IS '更新时间';
COMMENT ON COLUMN household_item.is_deleted IS '逻辑删除，0 未删除、1 已删除';
COMMENT ON CONSTRAINT ck_household_item_name ON household_item IS '名称不能为空白';
COMMENT ON CONSTRAINT ck_household_item_status ON household_item IS '限制使用状态范围';
COMMENT ON CONSTRAINT ck_household_item_deleted ON household_item IS '限制逻辑删除标记';
COMMENT ON CONSTRAINT ck_household_item_price ON household_item IS '单价非负';
COMMENT ON CONSTRAINT ck_household_item_period ON household_item IS '有效月数和更换周期为正数';
COMMENT ON CONSTRAINT ck_household_item_dates ON household_item IS '结束日期不早于开始日期';
CREATE INDEX idx_household_item_user ON household_item (user_id, id DESC) WHERE is_deleted = 0;
COMMENT ON INDEX idx_household_item_user IS '按用户分页读取有效用品';
CREATE INDEX idx_household_item_type ON household_item (type_id, user_id) WHERE is_deleted = 0;
COMMENT ON INDEX idx_household_item_type IS '按分类筛选并检查分类引用';
CREATE UNIQUE INDEX uk_attachment_household_cover ON attachment (biz_id)
  WHERE biz_type = 'household_item_cover' AND biz_id IS NOT NULL AND is_deleted = 0;
COMMENT ON INDEX uk_attachment_household_cover IS '每件生活用品最多一个有效封面';
COMMENT ON COLUMN "attachment"."biz_type" IS '附件用途：movie_cover/read_cover/device_cover/wardrobe_item_cover/household_item_cover/b_video_cover/avatar/bank_card_face/bank_card_template_face/cbti_personality_image/feedback/feedback_comment/honor_record/event_record';

INSERT INTO user_dict_data (id, parent_id, dict_type, dict_label, dict_value, sort_order, is_enabled) VALUES
  (261219030000000100, NULL, 'household_type', '口腔护理', 'household_1_0', 10, 1),
  (261219030000000101, 261219030000000100, 'household_type', '牙膏', 'household_1_1', 10, 1),
  (261219030000000102, 261219030000000100, 'household_type', '牙刷', 'household_1_2', 20, 1),
  (261219030000000103, 261219030000000100, 'household_type', '牙线', 'household_1_3', 30, 1),
  (261219030000000104, 261219030000000100, 'household_type', '漱口水', 'household_1_4', 40, 1),
  (261219030000000105, 261219030000000100, 'household_type', '刷头', 'household_1_5', 50, 1),
  (261219030000000200, NULL, 'household_type', '洗发护发', 'household_2_0', 20, 1),
  (261219030000000201, 261219030000000200, 'household_type', '洗发水', 'household_2_1', 10, 1),
  (261219030000000202, 261219030000000200, 'household_type', '护发素', 'household_2_2', 20, 1),
  (261219030000000203, 261219030000000200, 'household_type', '发膜', 'household_2_3', 30, 1),
  (261219030000000204, 261219030000000200, 'household_type', '护发精油', 'household_2_4', 40, 1),
  (261219030000000300, NULL, 'household_type', '身体护理', 'household_3_0', 30, 1),
  (261219030000000301, 261219030000000300, 'household_type', '沐浴露', 'household_3_1', 10, 1),
  (261219030000000302, 261219030000000300, 'household_type', '香皂', 'household_3_2', 20, 1),
  (261219030000000303, 261219030000000300, 'household_type', '洗手液', 'household_3_3', 30, 1),
  (261219030000000304, 261219030000000300, 'household_type', '磨砂膏', 'household_3_4', 40, 1),
  (261219030000000305, 261219030000000300, 'household_type', '身体乳', 'household_3_5', 50, 1),
  (261219030000000400, NULL, 'household_type', '面部护肤', 'household_4_0', 40, 1),
  (261219030000000401, 261219030000000400, 'household_type', '洗面奶', 'household_4_1', 10, 1),
  (261219030000000402, 261219030000000400, 'household_type', '爽肤水', 'household_4_2', 20, 1),
  (261219030000000403, 261219030000000400, 'household_type', '精华', 'household_4_3', 30, 1),
  (261219030000000404, 261219030000000400, 'household_type', '乳液', 'household_4_4', 40, 1),
  (261219030000000405, 261219030000000400, 'household_type', '面霜', 'household_4_5', 50, 1),
  (261219030000000406, 261219030000000400, 'household_type', '面膜', 'household_4_6', 60, 1),
  (261219030000000407, 261219030000000400, 'household_type', '防晒霜', 'household_4_7', 70, 1),
  (261219030000000500, NULL, 'household_type', '美妆彩妆', 'household_5_0', 50, 1),
  (261219030000000501, 261219030000000500, 'household_type', '口红', 'household_5_1', 10, 1),
  (261219030000000502, 261219030000000500, 'household_type', '粉底', 'household_5_2', 20, 1),
  (261219030000000503, 261219030000000500, 'household_type', '眉笔', 'household_5_3', 30, 1),
  (261219030000000504, 261219030000000500, 'household_type', '眼影', 'household_5_4', 40, 1),
  (261219030000000505, 261219030000000500, 'household_type', '腮红', 'household_5_5', 50, 1),
  (261219030000000506, 261219030000000500, 'household_type', '卸妆用品', 'household_5_6', 60, 1),
  (261219030000000600, NULL, 'household_type', '个人护理', 'household_6_0', 60, 1),
  (261219030000000601, 261219030000000600, 'household_type', '剃须刀', 'household_6_1', 10, 1),
  (261219030000000602, 261219030000000600, 'household_type', '刀片', 'household_6_2', 20, 1),
  (261219030000000603, 261219030000000600, 'household_type', '护手霜', 'household_6_3', 30, 1),
  (261219030000000604, 261219030000000600, 'household_type', '润唇膏', 'household_6_4', 40, 1),
  (261219030000000605, 261219030000000600, 'household_type', '指甲剪', 'household_6_5', 50, 1),
  (261219030000000700, NULL, 'household_type', '香氛用品', 'household_7_0', 70, 1),
  (261219030000000701, 261219030000000700, 'household_type', '香水', 'household_7_1', 10, 1),
  (261219030000000702, 261219030000000700, 'household_type', '香薰', 'household_7_2', 20, 1),
  (261219030000000703, 261219030000000700, 'household_type', '香氛蜡烛', 'household_7_3', 30, 1),
  (261219030000000800, NULL, 'household_type', '纸品卫生', 'household_8_0', 80, 1),
  (261219030000000801, 261219030000000800, 'household_type', '抽纸', 'household_8_1', 10, 1),
  (261219030000000802, 261219030000000800, 'household_type', '卷纸', 'household_8_2', 20, 1),
  (261219030000000803, 261219030000000800, 'household_type', '湿巾', 'household_8_3', 30, 1),
  (261219030000000804, 261219030000000800, 'household_type', '卫生巾', 'household_8_4', 40, 1),
  (261219030000000805, 261219030000000800, 'household_type', '棉签', 'household_8_5', 50, 1),
  (261219030000000900, NULL, 'household_type', '家居清洁', 'household_9_0', 90, 1),
  (261219030000000901, 261219030000000900, 'household_type', '洗衣液', 'household_9_1', 10, 1),
  (261219030000000902, 261219030000000900, 'household_type', '洗洁精', 'household_9_2', 20, 1),
  (261219030000000903, 261219030000000900, 'household_type', '消毒液', 'household_9_3', 30, 1),
  (261219030000000904, 261219030000000900, 'household_type', '垃圾袋', 'household_9_4', 40, 1),
  (261219030000000905, 261219030000000900, 'household_type', '清洁工具', 'household_9_5', 50, 1),
  (261219030000001000, NULL, 'household_type', '厨房用品', 'household_10_0', 100, 1),
  (261219030000001001, 261219030000001000, 'household_type', '锅具', 'household_10_1', 10, 1),
  (261219030000001002, 261219030000001000, 'household_type', '餐具', 'household_10_2', 20, 1),
  (261219030000001003, 261219030000001000, 'household_type', '刀具', 'household_10_3', 30, 1),
  (261219030000001004, 261219030000001000, 'household_type', '水杯', 'household_10_4', 40, 1),
  (261219030000001005, 261219030000001000, 'household_type', '保鲜用品', 'household_10_5', 50, 1),
  (261219030000001100, NULL, 'household_type', '床上用品', 'household_11_0', 110, 1),
  (261219030000001101, 261219030000001100, 'household_type', '枕头', 'household_11_1', 10, 1),
  (261219030000001102, 261219030000001100, 'household_type', '被子', 'household_11_2', 20, 1),
  (261219030000001103, 261219030000001100, 'household_type', '床单', 'household_11_3', 30, 1),
  (261219030000001104, 261219030000001100, 'household_type', '被套', 'household_11_4', 40, 1),
  (261219030000001105, 261219030000001100, 'household_type', '枕套', 'household_11_5', 50, 1),
  (261219030000001200, NULL, 'household_type', '卫浴用品', 'household_12_0', 120, 1),
  (261219030000001201, 261219030000001200, 'household_type', '毛巾', 'household_12_1', 10, 1),
  (261219030000001202, 261219030000001200, 'household_type', '浴巾', 'household_12_2', 20, 1),
  (261219030000001203, 261219030000001200, 'household_type', '浴球', 'household_12_3', 30, 1),
  (261219030000001204, 261219030000001200, 'household_type', '脸盆', 'household_12_4', 40, 1),
  (261219030000001300, NULL, 'household_type', '收纳用品', 'household_13_0', 130, 1),
  (261219030000001301, 261219030000001300, 'household_type', '收纳箱', 'household_13_1', 10, 1),
  (261219030000001302, 261219030000001300, 'household_type', '收纳袋', 'household_13_2', 20, 1),
  (261219030000001303, 261219030000001300, 'household_type', '衣架', 'household_13_3', 30, 1),
  (261219030000001304, 261219030000001300, 'household_type', '挂钩', 'household_13_4', 40, 1),
  (261219030000001400, NULL, 'household_type', '其他用品', 'household_14_0', 140, 1),
  (261219030000001401, 261219030000001400, 'household_type', '雨伞', 'household_14_1', 10, 1),
  (261219030000001402, 261219030000001400, 'household_type', '打火机', 'household_14_2', 20, 1),
  (261219030000001403, 261219030000001400, 'household_type', '电池', 'household_14_3', 30, 1),
  (261219030000001404, 261219030000001400, 'household_type', '其他', 'household_14_4', 40, 1);

INSERT INTO sys_menu (id, parent_id, name, path, component, meta, sort_order, visible_clients, is_deleted, create_time, update_time)
SELECT 1704, id, 'Household', '/household', 'household/index',
  '{"icon":"lucide:shopping-bag","title":"生活用品"}', 3, 3, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM sys_menu WHERE path = '/goods' AND is_deleted = 0;
