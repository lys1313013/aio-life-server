-- 目的：持久化豆瓣观影和阅读导入的标题查询及重试进度。
-- 前置：PostgreSQL 18+，已执行此前的 Flyway 增量。
-- 影响：仅增加任务字段和索引，已有记录的数据不修改。
-- 重跑：由 Flyway 版本历史管理。
-- 执行：mvn -f tools/flyway/pom.xml compile flyway:migrate

ALTER TABLE movie
  ADD COLUMN douban_title_fetch_at TIMESTAMP,
  ADD COLUMN douban_title_fetch_attempts INTEGER NOT NULL DEFAULT 0;

ALTER TABLE read_record
  ADD COLUMN douban_title_fetch_at TIMESTAMP,
  ADD COLUMN douban_title_fetch_attempts INTEGER NOT NULL DEFAULT 0;

COMMENT ON COLUMN movie.douban_title_fetch_at IS '下次查询豆瓣标题的时间；执行中为租约到期时间，未排队为 NULL';
COMMENT ON COLUMN movie.douban_title_fetch_attempts IS '本轮查询豆瓣标题连续失败次数';
COMMENT ON COLUMN read_record.douban_title_fetch_at IS '下次查询豆瓣标题的时间；执行中为租约到期时间，未排队为 NULL';
COMMENT ON COLUMN read_record.douban_title_fetch_attempts IS '本轮查询豆瓣标题连续失败次数';

CREATE INDEX idx_movie_douban_title_fetch_due ON movie (douban_title_fetch_at, id)
  WHERE is_deleted = 0 AND platform = 'douban' AND douban_title_fetch_at IS NOT NULL;
CREATE INDEX idx_read_record_douban_title_fetch_due ON read_record (douban_title_fetch_at, id)
  WHERE is_deleted = 0 AND platform = 'douban' AND douban_title_fetch_at IS NOT NULL;

COMMENT ON INDEX idx_movie_douban_title_fetch_due IS '按可领取时间扫描待查询豆瓣标题的有效观影记录';
COMMENT ON INDEX idx_read_record_douban_title_fetch_due IS '按可领取时间扫描待查询豆瓣标题的有效阅读记录';
