-- 目的：将头像佩戴状态按账号保存在已有成就记录上。
-- 前置：PostgreSQL 18+，已执行 V20261220_07。
-- 影响：已有记录默认未佩戴，不回填设备偏好，不改变解锁、已读和进度。
-- 重跑：Flyway 事务执行一次，失败回滚，修复后重试。
-- 执行：通过独立 Flyway 迁移，验证未解锁不可佩戴、同一账号最多佩戴一枚。
ALTER TABLE user_achievement
  ADD COLUMN is_worn SMALLINT NOT NULL DEFAULT 0,
  ADD CONSTRAINT ck_user_achievement_worn CHECK (is_worn = 0 OR (is_worn = 1 AND unlocked_at IS NOT NULL));

CREATE UNIQUE INDEX uk_user_achievement_worn ON user_achievement (user_id)
  WHERE is_deleted = 0 AND is_worn = 1;

COMMENT ON COLUMN user_achievement.is_worn IS '头像佩戴状态，0=未佩戴，1=已佩戴';
COMMENT ON CONSTRAINT ck_user_achievement_worn ON user_achievement IS '只有已解锁的徽章可以佩戴';
COMMENT ON INDEX uk_user_achievement_worn IS '同一账号至多佩戴一枚有效徽章';
