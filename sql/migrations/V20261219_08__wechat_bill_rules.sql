-- 目的：按微信账单交易对方关键词映射公共支出类型，提供双端管理员菜单。
-- 前置：PostgreSQL 18+，已执行 V20261219_07；无系统管理父菜单时不创建孤立入口。
-- 影响：新增规则表和菜单，不预设业务分类 ID，不回填历史支出。
-- 重跑：Flyway 事务失败回滚，排除名称或菜单 ID 冲突后重试。
-- 执行：mvn -f tools/flyway/pom.xml compile flyway:migrate
CREATE TABLE wechat_bill_rule (
  id BIGINT PRIMARY KEY,
  keyword VARCHAR(100) NOT NULL,
  expense_type_id BIGINT NOT NULL,
  create_user BIGINT NOT NULL,
  create_time TIMESTAMP WITHOUT TIME ZONE NOT NULL,
  update_user BIGINT NOT NULL,
  update_time TIMESTAMP WITHOUT TIME ZONE NOT NULL,
  is_deleted SMALLINT NOT NULL DEFAULT 0,
  CONSTRAINT ck_wechat_bill_rule_keyword CHECK (keyword <> '' AND keyword = BTRIM(keyword)),
  CONSTRAINT ck_wechat_bill_rule_deleted CHECK (is_deleted IN (0, 1))
);
COMMENT ON TABLE wechat_bill_rule IS '微信账单导入公共分类规则';
COMMENT ON COLUMN wechat_bill_rule.id IS '规则ID，由应用生成雪花ID';
COMMENT ON COLUMN wechat_bill_rule.keyword IS '交易对方包含的关键词，优先匹配较长关键词，同长度按规则ID升序';
COMMENT ON COLUMN wechat_bill_rule.expense_type_id IS '公共支出类型ID，引用 user_dict_data 的 exp_type 公共项';
COMMENT ON COLUMN wechat_bill_rule.create_user IS '创建规则的管理员ID';
COMMENT ON COLUMN wechat_bill_rule.create_time IS '创建时间';
COMMENT ON COLUMN wechat_bill_rule.update_user IS '最近编辑或删除规则的管理员ID';
COMMENT ON COLUMN wechat_bill_rule.update_time IS '最近编辑或删除时间';
COMMENT ON COLUMN wechat_bill_rule.is_deleted IS '逻辑删除标记：0=未删除，1=已删除';
COMMENT ON CONSTRAINT ck_wechat_bill_rule_keyword ON wechat_bill_rule IS '禁止空关键词及首尾空格';
COMMENT ON CONSTRAINT ck_wechat_bill_rule_deleted ON wechat_bill_rule IS '仅允许有效和已删除两种状态';
CREATE UNIQUE INDEX uk_wechat_bill_rule_keyword ON wechat_bill_rule (keyword) WHERE is_deleted = 0;
COMMENT ON INDEX uk_wechat_bill_rule_keyword IS '同一关键词只能有一条有效规则，删除后可重新配置';
CREATE INDEX idx_wechat_bill_rule_type ON wechat_bill_rule (expense_type_id) WHERE is_deleted = 0;
COMMENT ON INDEX idx_wechat_bill_rule_type IS '公共支出类型变更时检查规则引用';

INSERT INTO sys_menu (id, parent_id, name, path, component, meta, roles, sort_order, visible_clients, is_deleted, create_time, update_time)
SELECT 1914, parent.id, 'WechatBillRules', '/system/wechat-bill-rules', 'system/wechat-bill-rules/index',
  '{"icon":"ant-design:wechat-outlined","title":"微信账单分类","authority":["admin"]}',
  'admin', 16, 3, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM sys_menu AS parent
WHERE parent.path = '/system' AND parent.is_deleted = 0;
