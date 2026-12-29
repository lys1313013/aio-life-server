-- 目的：保存每位用户的设备、衣物、订阅和生活用品列表顺序。
-- 前置：PostgreSQL 18+，已执行至 V20261229_02。
-- 影响：原记录和新记录默认为 0，不回填序号，不改变原有业务列和固定状态。
-- 重跑：Flyway 只执行一次，失败整笔回滚，排除原因后重新迁移。
-- 执行：mvn -f tools/flyway/pom.xml compile flyway:migrate
-- 验证：ItemOrderMigrationIT 从上一版升级并核对数据保留、默认值、约束与重复迁移。

ALTER TABLE device
  ADD COLUMN sort_order INTEGER NOT NULL DEFAULT 0,
  ADD CONSTRAINT ck_device_sort_order CHECK (sort_order >= 0);
COMMENT ON COLUMN device.sort_order IS '列表顺序，0 表示尚未编号，正数越小越靠前';
COMMENT ON CONSTRAINT ck_device_sort_order ON device IS '列表顺序不能为负数';

CREATE INDEX idx_device_user_sort ON device (user_id, is_pinned DESC, sort_order, id DESC) WHERE is_deleted = 0;
COMMENT ON INDEX idx_device_user_sort IS '按用户和列表顺序检索未删除记录';

ALTER TABLE wardrobe_item
  ADD COLUMN sort_order INTEGER NOT NULL DEFAULT 0,
  ADD CONSTRAINT ck_wardrobe_item_sort_order CHECK (sort_order >= 0);
COMMENT ON COLUMN wardrobe_item.sort_order IS '列表顺序，0 表示尚未编号，正数越小越靠前';
COMMENT ON CONSTRAINT ck_wardrobe_item_sort_order ON wardrobe_item IS '列表顺序不能为负数';

CREATE INDEX idx_wardrobe_item_user_sort ON wardrobe_item (user_id, is_pinned DESC, sort_order, id DESC) WHERE is_deleted = 0;
COMMENT ON INDEX idx_wardrobe_item_user_sort IS '按用户和列表顺序检索未删除记录';

ALTER TABLE membership_record
  ADD COLUMN sort_order INTEGER NOT NULL DEFAULT 0,
  ADD CONSTRAINT ck_membership_record_sort_order CHECK (sort_order >= 0);
COMMENT ON COLUMN membership_record.sort_order IS '列表顺序，0 表示尚未编号，正数越小越靠前';
COMMENT ON CONSTRAINT ck_membership_record_sort_order ON membership_record IS '列表顺序不能为负数';

CREATE INDEX idx_membership_record_user_sort ON membership_record (user_id, is_pinned DESC, sort_order, id DESC) WHERE is_deleted = 0;
COMMENT ON INDEX idx_membership_record_user_sort IS '按用户和列表顺序检索未删除记录';

ALTER TABLE household_item
  ADD COLUMN sort_order INTEGER NOT NULL DEFAULT 0,
  ADD CONSTRAINT ck_household_item_sort_order CHECK (sort_order >= 0);
COMMENT ON COLUMN household_item.sort_order IS '列表顺序，0 表示尚未编号，正数越小越靠前';
COMMENT ON CONSTRAINT ck_household_item_sort_order ON household_item IS '列表顺序不能为负数';

CREATE INDEX idx_household_item_user_sort ON household_item (user_id, sort_order, id DESC) WHERE is_deleted = 0;
COMMENT ON INDEX idx_household_item_user_sort IS '按用户和列表顺序检索未删除记录';
