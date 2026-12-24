-- 目的：为独立周期目标保存规则及按日手工记录，统计视图实时按业务日期统计。
-- 前置：PostgreSQL 18+，已升级至 V20261223_02。既有目标两列均为空，不改进度。
-- 重跑：一次性增量，由 Flyway 历史防重；失败整笔回滚。
-- 执行：mvn -f tools/flyway/pom.xml compile flyway:migrate
SET LOCAL lock_timeout = '5s';
ALTER TABLE goal
    ADD COLUMN cycle_rule jsonb,
    ADD COLUMN cycle_log jsonb,
    DROP CONSTRAINT ck_goal_progress_mode,
    ADD CONSTRAINT ck_goal_progress_mode CHECK (progress_mode IN ('manual','graphql','view')),
    ADD CONSTRAINT ck_goal_cycle CHECK (
        (cycle_rule IS NULL AND progress_mode <> 'view') OR
        (cycle_rule IS NOT NULL AND jsonb_typeof(cycle_rule) = 'object'
         AND progress_mode <> 'graphql' AND start_date IS NOT NULL
         AND type IS NOT NULL AND type BETWEEN 1 AND 6 AND target_value IS NOT NULL AND target_value > 0)
    );
COMMENT ON COLUMN goal.progress_mode IS '进度来源：manual 手动，graphql 自定义只读查询，view 统计视图';
COMMENT ON COLUMN goal.cycle_rule IS '周期规则与统计视图条件，NULL 表示一次性目标';
COMMENT ON COLUMN goal.cycle_log IS '周期目标按日手动记录、暂停区间及历史规则，由服务端维护';
COMMENT ON CONSTRAINT ck_goal_progress_mode ON goal IS '目标进度来源须为手动、自定义查询或统计视图';
COMMENT ON CONSTRAINT ck_goal_cycle ON goal IS '周期目标必须配置周期、开始日期及正数目标值';
