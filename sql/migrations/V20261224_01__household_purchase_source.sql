ALTER TABLE household_item
  ADD COLUMN source_platform varchar(16),
  ADD COLUMN source_order_id varchar(100) COLLATE "C",
  ADD COLUMN source_product_id varchar(100) COLLATE "C",
  ADD COLUMN source_item_id varchar(128) COLLATE "C",
  ADD COLUMN source_unit_index integer;

COMMENT ON COLUMN household_item.source_platform IS '采集来源平台，jd 京东、taobao 淘宝或天猫，手工录入为空';
COMMENT ON COLUMN household_item.source_order_id IS '来源订单号，无订单或手工录入为空';
COMMENT ON COLUMN household_item.source_product_id IS '来源商品 ID，手工录入为空';
COMMENT ON COLUMN household_item.source_item_id IS '来源订单的商品明细标识，无订单或手工录入为空';
COMMENT ON COLUMN household_item.source_unit_index IS '来源订单明细内从 1 开始的件序号，无订单或手工录入为空';

CREATE UNIQUE INDEX uk_household_item_user_source_unit
  ON household_item (user_id, source_platform, source_order_id, source_item_id, source_unit_index)
  WHERE is_deleted = 0 AND source_platform IS NOT NULL AND source_order_id IS NOT NULL
    AND source_item_id IS NOT NULL AND source_unit_index IS NOT NULL;
COMMENT ON INDEX uk_household_item_user_source_unit IS '同一用户同一订单明细件只能有一条有效生活用品记录，手工和无订单录入不参与比较';
