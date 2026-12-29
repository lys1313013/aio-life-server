-- 目的：支持终生订阅，只有终生订阅不设到期日。
-- 前置：PostgreSQL 18+，已执行至 V20261228_01，membership_record.expiry_date 非空。
-- 影响：调整到期日约束和计费周期说明，不回填或修改已有记录。
-- 重跑：Flyway 成功后不重跑，失败按事务回滚，核查数据后重试。
-- 执行：通过 mvn -f tools/flyway/pom.xml compile flyway:migrate 执行，遇错停止。
-- 验证：LifetimeMembershipMigrationIT 核对原记录保留、两类订阅约束与重复迁移。

ALTER TABLE membership_record
  ALTER COLUMN expiry_date DROP NOT NULL,
  ADD CONSTRAINT ck_membership_record_lifetime CHECK (
    (billing_cycle = 'lifetime' AND expiry_date IS NULL AND monthly_amount = 0 AND auto_renew = 0)
    OR (billing_cycle <> 'lifetime' AND expiry_date IS NOT NULL)
  );

COMMENT ON CONSTRAINT ck_membership_record_lifetime ON membership_record IS '终生订阅无到期日、月均为零且不自动续费，其他订阅必须有到期日';
COMMENT ON COLUMN membership_record.expiry_date IS '到期日期，仅终生订阅为空';
COMMENT ON COLUMN membership_record.billing_cycle IS '计费周期（week=周，two_weeks=两周，month=月，two_months=两月，quarter=季，half_year=半年，year=年，two_years=两年，three_years=三年，five_years=五年，lifetime=终生）';
