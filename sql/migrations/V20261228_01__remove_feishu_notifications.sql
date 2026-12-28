-- PostgreSQL 18+，接续 V20261226_03。先停止旧实例，再通过独立 Flyway 迁移。
-- 移除飞书专用凭据表、图谱关系、偏好和投递载荷，停用并逻辑删除重试任务，保留调度日志。
-- 无需回填。单事务执行，失败回滚，排查后重试，成功后由 Flyway 跳过。
-- RemoveFeishuNotificationsMigrationIT 验证回滚、重复迁移和其他渠道数据保留。
UPDATE sys_scheduled_job
SET is_enabled = 0, is_deleted = 1, revision = revision + 1, update_time = CURRENT_TIMESTAMP
WHERE job_code = 'life.feishu-retry' AND is_deleted = 0;

DELETE FROM notification_preference WHERE channel = 'FEISHU';
DELETE FROM notification_delivery WHERE channel = 'FEISHU';
DELETE FROM query_schema_relation
WHERE source_table = 'notification_channel_config' OR target_table = 'notification_channel_config';
DROP TABLE notification_channel_config;

COMMENT ON COLUMN notification_preference.channel IS '通知渠道，STATION=站内，EMAIL=邮件，WECHAT_MINI=微信小程序';
COMMENT ON COLUMN notification_delivery.channel IS '异步投递渠道，WECHAT_MINI=微信小程序';
COMMENT ON COLUMN notification_delivery.biz_type IS '通知业务类型，HOME_CARD_REMINDER=首页卡片提醒';
COMMENT ON COLUMN notification_delivery.status IS 'PENDING/SENDING/SUCCESS/RETRY/FAILED/UNKNOWN';
