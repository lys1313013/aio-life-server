-- 目的：将闪念关联事件收拢为一条可编辑的备注。
-- 前置：PostgreSQL 18+，已执行此前的 Flyway 增量。
-- 影响：保留未删除事件的正文，按创建时间、ID 升序以换行拼接；无事件的闪念备注为空。
-- 重跑：由 Flyway 版本历史保证只执行一次，整次迁移失败时回滚。
-- 执行：mvn -f tools/flyway/pom.xml compile flyway:migrate

ALTER TABLE thought
  ADD COLUMN remark TEXT NOT NULL DEFAULT '';
COMMENT ON COLUMN thought.remark IS '闪念备注';

LOCK TABLE thought_rela_event IN SHARE MODE;
UPDATE thought AS t
SET remark = e.remark
FROM (
  SELECT thought_id, STRING_AGG(content, E'\n' ORDER BY create_time, id) AS remark
  FROM thought_rela_event
  WHERE is_deleted = 0
  GROUP BY thought_id
) AS e
WHERE t.id = e.thought_id;

DELETE FROM query_schema_relation
WHERE source_table = 'thought_rela_event' OR target_table = 'thought_rela_event';

DROP TABLE thought_rela_event;
