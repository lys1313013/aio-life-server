-- 目的：每日状态按人按日记录，保留最近使用的文字和贴纸，增加双端记录入口。
-- 前置：PostgreSQL 18+，V20261225_03 及之前迁移已执行。
-- 影响：不回填个人数据，不改已有记录或用户菜单设置。
-- 重跑：独立 Flyway 事务执行一次，冲突时回滚，排除冲突后重试。
-- 验证：检查用户隔离、单日唯一、历史文字去重、删除后重录及菜单可见性。

CREATE TABLE daily_status_record (
  id BIGINT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  status_date DATE NOT NULL,
  status_text VARCHAR(100) NOT NULL,
  sticker_key VARCHAR(64) COLLATE "C",
  create_user BIGINT NOT NULL,
  create_time TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_user BIGINT NOT NULL,
  update_time TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  is_deleted SMALLINT NOT NULL DEFAULT 0,
  CONSTRAINT ck_daily_status_record_text CHECK (status_text COLLATE "C" !~ '(^[[:space:]]|[[:space:]]$)' AND status_text <> ''),
  CONSTRAINT ck_daily_status_record_sticker CHECK (sticker_key IS NULL OR sticker_key ~ '^[a-z][a-z0-9-]*$'),
  CONSTRAINT ck_daily_status_record_deleted CHECK (is_deleted IN (0, 1))
);
COMMENT ON TABLE daily_status_record IS '每日状态记录';
COMMENT ON COLUMN daily_status_record.id IS '雪花主键';
COMMENT ON COLUMN daily_status_record.user_id IS '所属用户ID';
COMMENT ON COLUMN daily_status_record.status_date IS '状态所属本地日期';
COMMENT ON COLUMN daily_status_record.status_text IS '去掉首尾空白的状态文字';
COMMENT ON COLUMN daily_status_record.sticker_key IS '当天贴纸标识';
COMMENT ON COLUMN daily_status_record.create_user IS '创建人ID';
COMMENT ON COLUMN daily_status_record.create_time IS '创建时间';
COMMENT ON COLUMN daily_status_record.update_user IS '更新人ID';
COMMENT ON COLUMN daily_status_record.update_time IS '更新时间';
COMMENT ON COLUMN daily_status_record.is_deleted IS '逻辑删除标记，0 有效，1 已删除';
COMMENT ON CONSTRAINT ck_daily_status_record_text ON daily_status_record IS '状态文字非空且无首尾空白';
COMMENT ON CONSTRAINT ck_daily_status_record_sticker ON daily_status_record IS '贴纸标识为小写编码或空值';
COMMENT ON CONSTRAINT ck_daily_status_record_deleted ON daily_status_record IS '限制逻辑删除标记';
CREATE UNIQUE INDEX uk_daily_status_record_active ON daily_status_record (user_id, status_date) WHERE is_deleted = 0;
COMMENT ON INDEX uk_daily_status_record_active IS '每人每天至多一条有效状态';

CREATE TABLE daily_status_option (
  id BIGINT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  last_used_time TIMESTAMP WITHOUT TIME ZONE NOT NULL,
  status_text VARCHAR(100) NOT NULL,
  sticker_key VARCHAR(64) COLLATE "C",
  create_user BIGINT NOT NULL,
  create_time TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_user BIGINT NOT NULL,
  update_time TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  is_deleted SMALLINT NOT NULL DEFAULT 0,
  CONSTRAINT ck_daily_status_option_text CHECK (status_text COLLATE "C" !~ '(^[[:space:]]|[[:space:]]$)' AND status_text <> ''),
  CONSTRAINT ck_daily_status_option_sticker CHECK (sticker_key IS NULL OR sticker_key ~ '^[a-z][a-z0-9-]*$'),
  CONSTRAINT ck_daily_status_option_deleted CHECK (is_deleted IN (0, 1))
);
COMMENT ON TABLE daily_status_option IS '每日状态历史选项';
COMMENT ON COLUMN daily_status_option.id IS '雪花主键';
COMMENT ON COLUMN daily_status_option.user_id IS '所属用户ID';
COMMENT ON COLUMN daily_status_option.last_used_time IS '最近一次成功保存的时间';
COMMENT ON COLUMN daily_status_option.status_text IS '去掉首尾空白的状态文字';
COMMENT ON COLUMN daily_status_option.sticker_key IS '该文字上次保存的贴纸标识';
COMMENT ON COLUMN daily_status_option.create_user IS '创建人ID';
COMMENT ON COLUMN daily_status_option.create_time IS '创建时间';
COMMENT ON COLUMN daily_status_option.update_user IS '更新人ID';
COMMENT ON COLUMN daily_status_option.update_time IS '更新时间';
COMMENT ON COLUMN daily_status_option.is_deleted IS '逻辑删除标记，0 有效，1 已删除';
COMMENT ON CONSTRAINT ck_daily_status_option_text ON daily_status_option IS '状态文字非空且无首尾空白';
COMMENT ON CONSTRAINT ck_daily_status_option_sticker ON daily_status_option IS '贴纸标识为小写编码或空值';
COMMENT ON CONSTRAINT ck_daily_status_option_deleted ON daily_status_option IS '限制逻辑删除标记';
CREATE UNIQUE INDEX uk_daily_status_option_active ON daily_status_option (user_id, status_text) WHERE is_deleted = 0;
COMMENT ON INDEX uk_daily_status_option_active IS '每人每个状态文字只保留一个有效历史选项';

CREATE INDEX idx_daily_status_option_recent ON daily_status_option (user_id, last_used_time DESC, id DESC)
  WHERE is_deleted = 0;
COMMENT ON INDEX idx_daily_status_option_recent IS '按最近使用时间和主键稳定分页';

INSERT INTO sys_menu (id, parent_id, name, path, component, meta, icon_color, sort_order, visible_clients, is_deleted, create_time, update_time)
SELECT 1514, parent.id, 'DailyStatus', '/record/daily-status', 'my-hub/daily-status/index',
  '{"icon":"ph:calendar-dot-duotone","title":"每日状态","backTop":false}', '#4875B5', 11, 3, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM sys_menu AS parent
WHERE parent.path = '/record' AND parent.is_deleted = 0;
