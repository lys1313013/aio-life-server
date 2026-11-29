-- 目的：持久化观影记录的缺失封面补全进度。
-- 前置：PostgreSQL 18+，已执行此前的 Flyway 增量。
-- 影响：仅增加任务字段和索引，已有记录由用户从观影导入窗口发起补图。
-- 重跑：由 Flyway 版本历史保证只执行一次。
-- 执行：mvn -f tools/flyway/pom.xml compile flyway:migrate

ALTER TABLE movie
  ADD COLUMN cover_backfill_at TIMESTAMP,
  ADD COLUMN cover_backfill_attempts INTEGER NOT NULL DEFAULT 0;

COMMENT ON COLUMN movie.cover_backfill_at IS '下次可领取补封面任务的时间；执行中为租约到期时间，未排队为 NULL';
COMMENT ON COLUMN movie.cover_backfill_attempts IS '本轮补封面连续失败次数，重新提交或成功后归零';

CREATE INDEX idx_movie_cover_backfill_due ON movie (cover_backfill_at, id)
  WHERE is_deleted = 0 AND cover_backfill_at IS NOT NULL;
COMMENT ON INDEX idx_movie_cover_backfill_due IS '按可领取时间扫描待补封面的有效观影记录';
