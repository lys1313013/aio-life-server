-- 目的：搭配支持多个预设或自定义场景，按任一场景精确匹配。
-- 前置：PostgreSQL 18+ 已迁移至 V20261225_01，wardrobe_outfit.scene 为可空 VARCHAR(50)。
-- 影响：原值（含逻辑删除行）整体转为单元素数组，NULL 保持不变。改列会锁表并重写数据。
-- 重跑：由 Flyway 历史防重，失败后事务回滚，排除原因再重试。
-- 验证：WardrobeOutfitMigrationIT 检查旧值、空值、关联明细、数组约束和重复迁移。
DROP INDEX idx_wardrobe_outfit_scene;
ALTER TABLE wardrobe_outfit DROP CONSTRAINT ck_wardrobe_outfit_scene;
ALTER TABLE wardrobe_outfit ALTER COLUMN scene TYPE JSONB
  USING CASE WHEN scene IS NOT NULL THEN jsonb_build_array(scene) END;

ALTER TABLE wardrobe_outfit ADD CONSTRAINT ck_wardrobe_outfit_scene CHECK (
  scene IS NULL OR (
    jsonb_typeof(scene) = 'array' AND scene <> '[]'::jsonb
    AND NOT jsonb_path_exists(scene, 'strict $[*] ? (
      @.type() != "string" || @ == "全部" || @ == "其他" ||
      @ like_regex "^ | $" || !(@ like_regex "^.{1,50}$" flag "s")
    )')
  )
);
COMMENT ON COLUMN wardrobe_outfit.scene IS '搭配场景字符串数组，按选择顺序去重，NULL 表示未填写';
COMMENT ON CONSTRAINT ck_wardrobe_outfit_scene ON wardrobe_outfit IS '非空场景数组，每项 1 至 50 字，不含首尾空格，不保存全部或其他';

CREATE INDEX idx_wardrobe_outfit_scene ON wardrobe_outfit USING GIN (scene)
  WHERE is_deleted = 0 AND scene IS NOT NULL;
COMMENT ON INDEX idx_wardrobe_outfit_scene IS '有效搭配按任一场景匹配，配合用户最近更新索引筛选';
