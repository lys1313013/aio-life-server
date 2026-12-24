-- 目的：记录衣橱搭配及每件衣物的两种画布布局。
-- 前置：PostgreSQL 18+，已执行 V20261223_05，已有 wardrobe_item 和 attachment。
-- 影响：仅新增两张空表和索引，不改动或回填衣物、分类和照片。
-- 重跑：由 Flyway 历史防重，失败事务整体回滚，排除原因后重试。
-- 执行：核实目标库并获得授权后 mvn -f tools/flyway/pom.xml compile flyway:migrate flyway:validate。
-- 验证：WardrobeOutfitMigrationIT 从前一版升级并校验原数据、约束、同类多件和软删除后重用。

CREATE TABLE wardrobe_outfit (
  id BIGINT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  name VARCHAR(100) NOT NULL,
  scene VARCHAR(50),
  season JSONB,
  display_mode VARCHAR(8) NOT NULL DEFAULT 'WEAR',
  rating SMALLINT NOT NULL DEFAULT 0,
  remark VARCHAR(500),
  version INTEGER NOT NULL DEFAULT 1,
  create_user BIGINT,
  create_time TIMESTAMP(0) WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_user BIGINT,
  update_time TIMESTAMP(0) WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  is_deleted SMALLINT NOT NULL DEFAULT 0,
  CONSTRAINT ck_wardrobe_outfit_name CHECK (BTRIM(name) <> ''),
  CONSTRAINT ck_wardrobe_outfit_scene CHECK (scene IS NULL OR (scene = BTRIM(scene) AND scene NOT IN ('', '全部', '其他'))),
  CONSTRAINT ck_wardrobe_outfit_season CHECK (season IS NULL OR (
    jsonb_typeof(season) = 'array' AND
    jsonb_array_length(CASE WHEN jsonb_typeof(season) = 'array' THEN season ELSE '[]'::JSONB END) BETWEEN 1 AND 4 AND
    season <@ '["春","夏","秋","冬"]'::JSONB
  )),
  CONSTRAINT ck_wardrobe_outfit_mode CHECK (display_mode IN ('FLAT', 'WEAR')),
  CONSTRAINT ck_wardrobe_outfit_rating CHECK (rating BETWEEN 0 AND 5),
  CONSTRAINT ck_wardrobe_outfit_version CHECK (version > 0),
  CONSTRAINT ck_wardrobe_outfit_deleted CHECK (is_deleted IN (0, 1))
);

COMMENT ON TABLE wardrobe_outfit IS '衣橱搭配，封面按所选布局和衣物当前照片绘制';
COMMENT ON COLUMN wardrobe_outfit.id IS '搭配ID，应用生成雪花ID';
COMMENT ON COLUMN wardrobe_outfit.user_id IS '所属用户ID，用于用户数据隔离';
COMMENT ON COLUMN wardrobe_outfit.name IS '搭配名称，可重名，创建时未填写由应用生成';
COMMENT ON COLUMN wardrobe_outfit.scene IS '自填场景，NULL表示未填写';
COMMENT ON COLUMN wardrobe_outfit.season IS '适用季节数组，春、夏、秋、冬，NULL表示未填写';
COMMENT ON COLUMN wardrobe_outfit.display_mode IS '封面与编辑默认布局，FLAT自由平铺、WEAR穿着排列';
COMMENT ON COLUMN wardrobe_outfit.rating IS '喜爱度，0未评分，1至5颗红心';
COMMENT ON COLUMN wardrobe_outfit.remark IS '备注，NULL表示未填写';
COMMENT ON COLUMN wardrobe_outfit.version IS '乐观锁版本，从1开始，每次保存或衣物换图后递增';
COMMENT ON COLUMN wardrobe_outfit.create_user IS '创建人用户ID，未记录时为空';
COMMENT ON COLUMN wardrobe_outfit.create_time IS '创建时间';
COMMENT ON COLUMN wardrobe_outfit.update_user IS '最后更新人用户ID，未记录时为空';
COMMENT ON COLUMN wardrobe_outfit.update_time IS '最后更新时间';
COMMENT ON COLUMN wardrobe_outfit.is_deleted IS '逻辑删除标记，0未删除、1已删除';
COMMENT ON CONSTRAINT ck_wardrobe_outfit_name ON wardrobe_outfit IS '搭配名称不得为空白';
COMMENT ON CONSTRAINT ck_wardrobe_outfit_scene ON wardrobe_outfit IS '场景去首尾空格，不保存筛选和录入操作词';
COMMENT ON CONSTRAINT ck_wardrobe_outfit_season ON wardrobe_outfit IS '仅保存有效的非空季节数组或空值';
COMMENT ON CONSTRAINT ck_wardrobe_outfit_mode ON wardrobe_outfit IS '展示模式限自由平铺或穿着排列';
COMMENT ON CONSTRAINT ck_wardrobe_outfit_rating ON wardrobe_outfit IS '喜爱度限定在未评分到五颗心之间';
COMMENT ON CONSTRAINT ck_wardrobe_outfit_version ON wardrobe_outfit IS '版本号从1开始';
COMMENT ON CONSTRAINT ck_wardrobe_outfit_deleted ON wardrobe_outfit IS '仅允许有效和已删除两种状态';

CREATE INDEX idx_wardrobe_outfit_user_recent ON wardrobe_outfit (user_id, update_time DESC, id DESC) WHERE is_deleted = 0;
COMMENT ON INDEX idx_wardrobe_outfit_user_recent IS '按用户最近更新顺序稳定分页';
CREATE INDEX idx_wardrobe_outfit_scene ON wardrobe_outfit (user_id, scene, update_time DESC, id DESC) WHERE is_deleted = 0 AND scene IS NOT NULL;
COMMENT ON INDEX idx_wardrobe_outfit_scene IS '按用户筛选有效搭配与汇总使用过的场景';

CREATE TABLE wardrobe_outfit_item (
  id BIGINT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  outfit_id BIGINT NOT NULL,
  item_id BIGINT NOT NULL,
  sort_order INTEGER NOT NULL,
  flat_layout JSONB NOT NULL,
  wear_layout JSONB NOT NULL,
  create_user BIGINT,
  create_time TIMESTAMP(0) WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_user BIGINT,
  update_time TIMESTAMP(0) WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  is_deleted SMALLINT NOT NULL DEFAULT 0,
  CONSTRAINT ck_wardrobe_outfit_item_sort CHECK (sort_order >= 0),
  CONSTRAINT ck_wardrobe_outfit_item_layout CHECK (
    jsonb_typeof(flat_layout) = 'object' AND jsonb_typeof(wear_layout) = 'object' AND
    jsonb_exists_all(flat_layout, ARRAY['x','y','w','h','r','z','manual']) AND
    jsonb_exists_all(wear_layout, ARRAY['x','y','w','h','r','z','manual'])
  ),
  CONSTRAINT ck_wardrobe_outfit_item_deleted CHECK (is_deleted IN (0, 1))
);

COMMENT ON TABLE wardrobe_outfit_item IS '搭配内已保存的本人衣物，位置与取景仅作用于当前搭配';
COMMENT ON COLUMN wardrobe_outfit_item.id IS '搭配明细ID，应用生成雪花ID';
COMMENT ON COLUMN wardrobe_outfit_item.user_id IS '所属用户ID，与搭配和衣物一致';
COMMENT ON COLUMN wardrobe_outfit_item.outfit_id IS '所属搭配ID，逻辑关联wardrobe_outfit.id';
COMMENT ON COLUMN wardrobe_outfit_item.item_id IS '衣物ID，逻辑关联wardrobe_item.id';
COMMENT ON COLUMN wardrobe_outfit_item.sort_order IS '选入顺序，从0开始，独立于画布图层';
COMMENT ON COLUMN wardrobe_outfit_item.flat_layout IS '自由平铺布局，中心和宽高为百分比、旋转为角度，包含图层、手调标记与可选取景';
COMMENT ON COLUMN wardrobe_outfit_item.wear_layout IS '穿着排列布局，中心和宽高为百分比、旋转为角度，包含图层、手调标记与可选取景';
COMMENT ON COLUMN wardrobe_outfit_item.create_user IS '创建人用户ID，未记录时为空';
COMMENT ON COLUMN wardrobe_outfit_item.create_time IS '创建时间';
COMMENT ON COLUMN wardrobe_outfit_item.update_user IS '最后更新人用户ID，未记录时为空';
COMMENT ON COLUMN wardrobe_outfit_item.update_time IS '最后更新时间';
COMMENT ON COLUMN wardrobe_outfit_item.is_deleted IS '逻辑删除标记，0未删除、1已删除';
COMMENT ON CONSTRAINT ck_wardrobe_outfit_item_sort ON wardrobe_outfit_item IS '选入顺序不得为负数';
COMMENT ON CONSTRAINT ck_wardrobe_outfit_item_layout ON wardrobe_outfit_item IS '两种布局均需包含完整几何属性和手调标记';
COMMENT ON CONSTRAINT ck_wardrobe_outfit_item_deleted ON wardrobe_outfit_item IS '仅允许有效和已删除两种状态';

CREATE UNIQUE INDEX uk_wardrobe_outfit_item_active ON wardrobe_outfit_item (user_id, outfit_id, item_id) WHERE is_deleted = 0;
COMMENT ON INDEX uk_wardrobe_outfit_item_active IS '同一搭配同一件衣物仅允许一条有效关联，同类不同件可共存';
CREATE INDEX idx_wardrobe_outfit_item_reverse ON wardrobe_outfit_item (user_id, item_id, outfit_id) WHERE is_deleted = 0;
COMMENT ON INDEX idx_wardrobe_outfit_item_reverse IS '反查衣物使用的搭配，支持删除前引用检查和换图更新';
