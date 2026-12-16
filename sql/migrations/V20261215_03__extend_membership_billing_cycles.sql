-- 目的：补充订阅两月、两年、三年和五年计费周期的编码说明。
-- 前置：PostgreSQL 18+，按 Flyway 版本顺序执行，membership_record.billing_cycle 已存在。
-- 影响：仅更新列注释，不回填数据，不改变列类型、默认值和约束。
-- 重跑：相同注释可重复设置，失败由 Flyway 回滚，修正原因后重试。
-- 执行：mvn -f tools/flyway/pom.xml compile flyway:migrate flyway:validate。
-- 验证：通过 col_description 核对十种周期，列仍为 VARCHAR(20) NOT NULL，默认值为 month。

COMMENT ON COLUMN membership_record.billing_cycle IS '计费周期（week=周，two_weeks=两周，month=月，two_months=两月，quarter=季，half_year=半年，year=年，two_years=两年，three_years=三年，five_years=五年）';
