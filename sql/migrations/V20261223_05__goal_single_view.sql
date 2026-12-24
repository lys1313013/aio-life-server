-- 目的：一次性目标也可直接选择统计视图，在指定起止日期内计算，不开启重复。
-- 前置：PostgreSQL 18+，已执行 V20261223_04。原有周期及手动、GraphQL 目标无需转换。
-- 影响：新增可空配置列，调整目标约束。保留所有业务数据。
-- 重跑：由 Flyway 历史防重，失败时整笔回滚。执行 mvn -f tools/flyway/pom.xml compile flyway:migrate。
SET LOCAL lock_timeout = '5s';
ALTER TABLE goal
    ADD COLUMN view_measure jsonb,
    DROP CONSTRAINT ck_goal_cycle,
    ADD CONSTRAINT ck_goal_cycle CHECK (
        (cycle_rule IS NULL AND (
            (progress_mode <> 'view' AND view_measure IS NULL) OR
            (progress_mode = 'view' AND view_measure IS NOT NULL AND jsonb_typeof(view_measure) = 'object'
             AND start_date IS NOT NULL AND end_date IS NOT NULL AND end_date >= start_date
             AND target_value IS NOT NULL AND target_value > 0)
        )) OR
        (cycle_rule IS NOT NULL AND jsonb_typeof(cycle_rule) = 'object' AND view_measure IS NULL
         AND progress_mode <> 'graphql' AND start_date IS NOT NULL
         AND type IS NOT NULL AND type BETWEEN 1 AND 6 AND target_value IS NOT NULL AND target_value > 0)
    );
COMMENT ON COLUMN goal.view_measure IS '一次性自动统计的视图标识、字段、聚合方式和筛选条件，其他模式为空';
COMMENT ON CONSTRAINT ck_goal_cycle ON goal IS '一次性视图统计需有效日期与正目标值；周期目标仅由周期规则定义指标';
