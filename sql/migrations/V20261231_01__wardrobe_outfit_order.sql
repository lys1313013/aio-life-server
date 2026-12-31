-- 目的：按用户保存衣橱搭配列表顺序，独立于搭配内的选品顺序和画布图层。
-- 前置：PostgreSQL 18+，已执行至 V20261230_03。
-- 影响：现有和新增搭配的顺序默认为 0，不回填序号，不改变内容、版本和更新时间。
-- 重跑：Flyway 只执行一次，失败整笔回滚，排除原因后重新迁移。
-- 执行：核实目标库并获得授权后 mvn -f tools/flyway/pom.xml compile flyway:migrate flyway:validate。
-- 验证：WardrobeOutfitMigrationIT 从上一版升级，核对原搭配与明细、默认值、约束和重复迁移。

ALTER TABLE wardrobe_outfit
  ADD COLUMN sort_order INTEGER NOT NULL DEFAULT 0,
  ADD CONSTRAINT ck_wardrobe_outfit_sort_order CHECK (sort_order >= 0);
COMMENT ON COLUMN wardrobe_outfit.sort_order IS '搭配列表顺序，0 表示尚未编号，正数越小越靠前';
COMMENT ON CONSTRAINT ck_wardrobe_outfit_sort_order ON wardrobe_outfit IS '搭配列表顺序不能为负数';

CREATE INDEX idx_wardrobe_outfit_user_sort ON wardrobe_outfit (user_id, sort_order, update_time DESC, id DESC) WHERE is_deleted = 0;
COMMENT ON INDEX idx_wardrobe_outfit_user_sort IS '按用户和个人顺序分页查询有效搭配，未编号时最近更新优先';
