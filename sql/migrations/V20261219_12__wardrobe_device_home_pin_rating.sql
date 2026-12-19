-- 目的：为衣物和设备增加首页固定与喜爱度，另为衣物增加与设备一致的状态。
-- 前置：PostgreSQL 18+，已执行 V20261219_11。
-- 影响：现有记录和未指定偏好的新增记录均默认不固定、未评分；衣物默认使用中，不改动来源和附件。
-- 重跑：Flyway 只执行一次，失败整笔回滚后可重试。
-- 执行：mvn -f tools/flyway/pom.xml compile flyway:migrate
-- 验证：PostgresqlMigrationIT 验证旧记录、默认值、清空及越界拒绝。
SET LOCAL lock_timeout = '5s';

ALTER TABLE device
    ADD COLUMN is_pinned smallint NOT NULL DEFAULT 0,
    ADD COLUMN rating smallint NOT NULL DEFAULT 0,
    ADD CONSTRAINT ck_device_is_pinned CHECK (is_pinned IN (0, 1)),
    ADD CONSTRAINT ck_device_rating CHECK (rating BETWEEN 0 AND 5);
COMMENT ON COLUMN device.is_pinned IS '是否固定到首页：0=否，1=是';
COMMENT ON COLUMN device.rating IS '喜爱度：0=未评分，1至5表示红心数量';

ALTER TABLE wardrobe_item
    ADD COLUMN is_pinned smallint NOT NULL DEFAULT 0,
    ADD COLUMN rating smallint NOT NULL DEFAULT 0,
    ADD COLUMN status varchar(1) NOT NULL DEFAULT '1',
    ADD CONSTRAINT ck_wardrobe_item_status CHECK (status IN ('1', '2', '3', '4')),
    ADD CONSTRAINT ck_wardrobe_item_is_pinned CHECK (is_pinned IN (0, 1)),
    ADD CONSTRAINT ck_wardrobe_item_rating CHECK (rating BETWEEN 0 AND 5);
COMMENT ON COLUMN wardrobe_item.is_pinned IS '是否固定到首页：0=否，1=是';
COMMENT ON COLUMN wardrobe_item.rating IS '喜爱度：0=未评分，1至5表示红心数量';
COMMENT ON COLUMN wardrobe_item.status IS '衣物状态：1=使用中，4=吃灰中，2=已损坏，3=已送人';
