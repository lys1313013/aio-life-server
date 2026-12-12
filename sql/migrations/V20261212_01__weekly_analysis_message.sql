-- PostgreSQL 18+，在 V20261211_01 后由 Flyway 执行一次。
-- 已有消息两列均为空，无需回填。验证普通消息可写、同一接收人同一周只能投递一次。
ALTER TABLE message
    ADD COLUMN weekly_start date,
    ADD COLUMN weekly_snapshot jsonb,
    ADD CONSTRAINT ck_message_weekly_analysis CHECK (
        (weekly_start IS NULL AND weekly_snapshot IS NULL)
        OR (type = 0 AND weekly_start IS NOT NULL AND EXTRACT(ISODOW FROM weekly_start) = 1
            AND weekly_snapshot IS NOT NULL AND jsonb_typeof(weekly_snapshot) = 'object')
    );

COMMENT ON COLUMN message.weekly_start IS '一周生活分析对应的上海自然周周一，仅周报消息填写';
COMMENT ON COLUMN message.weekly_snapshot IS '投递时的周报统计快照，仅向接收人按当前来源权限返回';
COMMENT ON CONSTRAINT ck_message_weekly_analysis ON message IS '周报只允许系统通知，周一日期和统计快照同时存在';

CREATE UNIQUE INDEX uq_message_weekly_receiver ON message (receiver_id, weekly_start)
    WHERE weekly_start IS NOT NULL;
COMMENT ON INDEX uq_message_weekly_receiver IS '按接收人和周一去重，删除消息后补跑也不重复投递';
