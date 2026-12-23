-- 目的：增加个人标签及支出标签引用。
-- 前置：PostgreSQL 18+，已执行至 V20261220_09。
-- 影响：已有支出默认无标签，不回填其他业务的文本标签。
-- 重跑：一次性增量，由 Flyway 版本历史防止重复执行。
-- 执行：通过 mvn -f tools/flyway/pom.xml compile flyway:migrate 执行，遇错停止。
CREATE TABLE user_tag (
  id BIGINT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  name VARCHAR(50) NOT NULL,
  color VARCHAR(20),
  icon VARCHAR(100),
  scope VARCHAR(20) COLLATE "C" NOT NULL,
  biz_types JSONB NOT NULL,
  sort_order INTEGER NOT NULL DEFAULT 0,
  is_enabled SMALLINT NOT NULL DEFAULT 1,
  remark VARCHAR(500),
  is_deleted SMALLINT NOT NULL DEFAULT 0,
  create_user BIGINT NOT NULL,
  create_time TIMESTAMP(0) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_user BIGINT NOT NULL,
  update_time TIMESTAMP(0) NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT ck_user_tag_name CHECK (name = BTRIM(name) AND name <> ''),
  CONSTRAINT ck_user_tag_status CHECK (is_enabled IN (0,1) AND is_deleted IN (0,1)),
  CONSTRAINT ck_user_tag_scope CHECK (
    (scope = 'GLOBAL' AND biz_types = '[]'::JSONB)
    OR (scope = 'SELECTED' AND JSONB_TYPEOF(biz_types) = 'array' AND biz_types <> '[]'::JSONB
        AND NOT JSONB_PATH_EXISTS(biz_types, 'strict $[*] ? (@.type() != "string" || @ == "")'))
  )
);
COMMENT ON TABLE user_tag IS '用户私有标签，作用范围仅决定本人可选用的业务';
COMMENT ON COLUMN user_tag.id IS '标签主键';
COMMENT ON COLUMN user_tag.user_id IS '所属用户ID';
COMMENT ON COLUMN user_tag.name IS '标签名称，同一用户未删除标签不可重名';
COMMENT ON COLUMN user_tag.color IS '标签颜色，十六进制 RGB';
COMMENT ON COLUMN user_tag.icon IS '标签图标名称';
COMMENT ON COLUMN user_tag.scope IS '适用范围，GLOBAL 全部已接入业务，SELECTED 指定业务';
COMMENT ON COLUMN user_tag.biz_types IS '业务编码字符串数组，全局必须为空，指定业务至少一项';
COMMENT ON COLUMN user_tag.sort_order IS '显示顺序，数值小的在前';
COMMENT ON COLUMN user_tag.is_enabled IS '1 启用，0 停用并保留历史关联';
COMMENT ON COLUMN user_tag.remark IS '标签备注';
COMMENT ON COLUMN user_tag.is_deleted IS '逻辑删除，0 未删除，1 已删除';
COMMENT ON COLUMN user_tag.create_user IS '创建人ID';
COMMENT ON COLUMN user_tag.create_time IS '创建时间';
COMMENT ON COLUMN user_tag.update_user IS '最后更新人ID';
COMMENT ON COLUMN user_tag.update_time IS '最后更新时间';
COMMENT ON CONSTRAINT ck_user_tag_name ON user_tag IS '名称非空且无首尾空格';
COMMENT ON CONSTRAINT ck_user_tag_status ON user_tag IS '启用和删除状态仅允许数字零或一';
COMMENT ON CONSTRAINT ck_user_tag_scope ON user_tag IS '指定业务不能为空，清空选择不能隐式转为全局';

CREATE UNIQUE INDEX uk_user_tag_owner_name ON user_tag (user_id, name) WHERE is_deleted = 0;
CREATE INDEX idx_user_tag_owner_order ON user_tag (user_id, is_enabled, sort_order, id) WHERE is_deleted = 0;
COMMENT ON INDEX uk_user_tag_owner_name IS '同一用户未删除标签名称唯一，包含停用标签';
COMMENT ON INDEX idx_user_tag_owner_order IS '按用户和启用状态列出标签';

ALTER TABLE expense ADD COLUMN tag_ids JSONB NOT NULL DEFAULT '[]'::JSONB;
ALTER TABLE expense ADD CONSTRAINT ck_expense_tag_ids CHECK (
  JSONB_TYPEOF(tag_ids) = 'array'
  AND NOT JSONB_PATH_EXISTS(tag_ids, 'strict $[*] ? (@.type() != "string" || !(@ like_regex "^[1-9][0-9]*$"))')
);
COMMENT ON COLUMN expense.tag_ids IS '去重的用户标签ID字符串数组，空数组表示无标签';
COMMENT ON CONSTRAINT ck_expense_tag_ids ON expense IS '支出标签只能存储正整数形式的字符串ID';
CREATE INDEX idx_expense_tag_ids ON expense USING GIN (tag_ids) WHERE is_deleted = 0;
COMMENT ON INDEX idx_expense_tag_ids IS '按标签筛选未删除的支出';
