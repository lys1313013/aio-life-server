-- PostgreSQL 18+，接续 V20261225_02。既有任务按 CRON 回填，保留时间、启停、版本及日志。
-- 单事务 DDL，失败回滚后排查重试，成功后由 Flyway 跳过。ScheduledJobMigrationIT 验证升级和互斥约束。
ALTER TABLE sys_scheduled_job
    ALTER COLUMN cron DROP NOT NULL,
    ADD COLUMN schedule_type varchar(16) NOT NULL DEFAULT 'CRON',
    ADD COLUMN interval_ms integer,
    ADD COLUMN initial_delay_ms integer,
    ADD COLUMN next_trigger_time timestamp(3) without time zone,
    ADD CONSTRAINT sys_scheduled_job_schedule_check CHECK (
        (schedule_type = 'CRON' AND cron IS NOT NULL AND interval_ms IS NULL
            AND initial_delay_ms IS NULL AND next_trigger_time IS NULL)
        OR (schedule_type IN ('FIXED_DELAY', 'FIXED_RATE') AND cron IS NULL
            AND interval_ms IS NOT NULL AND interval_ms >= 1000
            AND initial_delay_ms IS NOT NULL AND initial_delay_ms >= 0)
    );

COMMENT ON COLUMN sys_scheduled_job.cron IS '仅CRON使用，六段Spring Cron，秒为单个整数，每分钟最多一次';
COMMENT ON COLUMN sys_scheduled_job.schedule_type IS '调度方式，CRON按日历，FIXED_DELAY按完成后延迟，FIXED_RATE按固定周期';
COMMENT ON COLUMN sys_scheduled_job.interval_ms IS '间隔毫秒数，至少1000，CRON为空';
COMMENT ON COLUMN sys_scheduled_job.initial_delay_ms IS '首次延迟毫秒数，0表示立即触发，CRON为空';
COMMENT ON COLUMN sys_scheduled_job.next_trigger_time IS '间隔任务下次计划时间（北京时间），未排期或CRON为空';
COMMENT ON CONSTRAINT sys_scheduled_job_schedule_check ON sys_scheduled_job IS '调度方式与执行参数必须匹配';
