-- 目的：将首页概览提醒选择与卡片展示开关分开，停用原力扣专属通知。
-- 前置：PostgreSQL 18+，已迁移至 20261220.03。通过独立 Flyway migrate 执行。
-- 影响：已有卡片均不订阅，保留首页显示、排序、投递历史和反馈偏好。新任务由服务注册。
-- 重跑：失败时事务回滚，排除原因后重试，成功后不重复执行。
ALTER TABLE user_home_card_preference
  ADD COLUMN is_reminder_enabled SMALLINT NOT NULL DEFAULT 0,
  ADD CONSTRAINT ck_user_home_card_preference_reminder CHECK (is_reminder_enabled IN (0, 1));
COMMENT ON COLUMN user_home_card_preference.is_reminder_enabled IS '首页概览未完成提醒，0=未选择，1=已选择，仅卡片可见时生效';
COMMENT ON CONSTRAINT ck_user_home_card_preference_reminder ON user_home_card_preference IS '提醒开关只允许未选择和已选择';
CREATE INDEX idx_user_home_card_preference_reminder ON user_home_card_preference (user_id)
  WHERE is_reminder_enabled = 1 AND is_enabled = 1 AND is_deleted = 0;
COMMENT ON INDEX idx_user_home_card_preference_reminder IS '按用户分页检查已显示且选择提醒的卡片';

UPDATE sys_scheduled_job
SET is_enabled = 0, is_deleted = 1, revision = revision + 1, update_time = CURRENT_TIMESTAMP
WHERE job_code IN ('leetcode.check', 'leetcode.daily-question') AND is_deleted = 0;
UPDATE notification_delivery
SET status = 'FAILED', provider_code = 'RETIRED', next_retry_time = NULL, update_time = CURRENT_TIMESTAMP
WHERE biz_type IN ('LEETCODE_REMINDER', 'LEETCODE_DAILY') AND status IN ('PENDING', 'RETRY') AND is_deleted = 0;
UPDATE notification_preference
SET is_deleted = 1, update_time = CURRENT_TIMESTAMP
WHERE biz_type IN ('LEETCODE_REMINDER', 'LEETCODE_DAILY') AND is_deleted = 0;

COMMENT ON COLUMN notification_delivery.biz_type IS '通知业务类型，HOME_CARD_REMINDER=首页卡片提醒，FEEDBACK_ADMIN=新反馈，FEEDBACK_REPLY=反馈回复';
COMMENT ON COLUMN notification_preference.biz_type IS '通知业务类型，HOME_CARD_REMINDER=首页卡片提醒，FEEDBACK_ADMIN=新反馈，FEEDBACK_REPLY=反馈回复';
COMMENT ON COLUMN notification_preference.channel IS '通知渠道，STATION=站内，EMAIL=邮件，FEISHU=飞书，WECHAT_MINI=微信小程序';
COMMENT ON COLUMN notification_delivery.channel IS '异步投递渠道，FEISHU=飞书，WECHAT_MINI=微信小程序';
