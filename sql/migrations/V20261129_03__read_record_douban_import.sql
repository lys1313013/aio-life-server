-- 目的：保留豆瓣图书导出的出版信息、个人评分与状态标记日期。
-- 前置：PostgreSQL 18+，read_record 已存在。已有记录的新字段为空。
-- 执行：mvn -f tools/flyway/pom.xml compile flyway:migrate，重跑由 Flyway 历史控制。
ALTER TABLE read_record
    ALTER COLUMN author TYPE text,
    ADD COLUMN publication text,
    ADD COLUMN rating smallint CHECK (rating BETWEEN 1 AND 5),
    ADD COLUMN marked_date date;
COMMENT ON COLUMN read_record.publication IS '豆瓣导出的出版信息原文';
COMMENT ON COLUMN read_record.rating IS '个人豆瓣评分，1 至 5 星';
COMMENT ON COLUMN read_record.marked_date IS '豆瓣标记当前阅读状态的日期';
