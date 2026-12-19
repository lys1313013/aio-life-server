-- 目的：微信分类支持交易对方、商品说明、交易类型的任意非空条件组合。
-- 前置：PostgreSQL 18+，已执行 V20261219_08。保留原规则 ID 和交易对方条件。
-- 影响：旧规则的两项新条件为空，代表不限制。历史账单不变。
-- 执行：mvn -f tools/flyway/pom.xml compile flyway:migrate flyway:validate
-- 验证：PostgresqlMigrationIT 检查升级保留和预设。失败由 Flyway 事务回滚，修复后重试。
SET LOCAL lock_timeout = '5s';
ALTER TABLE wechat_bill_rule
  DROP CONSTRAINT ck_wechat_bill_rule_keyword,
  ADD COLUMN goods_keyword VARCHAR(100) NOT NULL DEFAULT '',
  ADD COLUMN transaction_type_keyword VARCHAR(100) NOT NULL DEFAULT '';
DROP INDEX uk_wechat_bill_rule_keyword;

ALTER TABLE wechat_bill_rule ADD CONSTRAINT ck_wechat_bill_rule_conditions CHECK (
  keyword = BTRIM(keyword) AND goods_keyword = BTRIM(goods_keyword)
  AND transaction_type_keyword = BTRIM(transaction_type_keyword)
  AND (keyword <> '' OR goods_keyword <> '' OR transaction_type_keyword <> '')
);
CREATE UNIQUE INDEX uk_wechat_bill_rule_conditions
  ON wechat_bill_rule (keyword, goods_keyword, transaction_type_keyword) WHERE is_deleted = 0;
COMMENT ON TABLE wechat_bill_rule IS '微信公共分类规则，各非空条件同时包含匹配，按条件数降序、总字符数降序、ID升序取首条';
COMMENT ON COLUMN wechat_bill_rule.keyword IS '交易对方包含的关键词，空串表示不限';
COMMENT ON COLUMN wechat_bill_rule.goods_keyword IS '微信商品说明包含的关键词，空串表示不限';
COMMENT ON COLUMN wechat_bill_rule.transaction_type_keyword IS '微信交易类型包含的关键词，空串表示不限';
COMMENT ON CONSTRAINT ck_wechat_bill_rule_conditions ON wechat_bill_rule IS '至少一项非空，各项去除首尾空格';
COMMENT ON INDEX uk_wechat_bill_rule_conditions IS '未删除规则的三个匹配条件组合唯一';
COMMENT ON COLUMN wechat_bill_rule.id IS '规则ID，公共预设使用固定编号，管理员新增使用雪花ID';
COMMENT ON COLUMN wechat_bill_rule.create_user IS '创建管理员ID，0表示系统预设';
COMMENT ON COLUMN wechat_bill_rule.update_user IS '最近编辑或删除的管理员ID，0表示系统预设';
