-- 目的：记录个人成就与第三方每日事实，增加成就图鉴双端菜单。
-- 前置：PostgreSQL 18+，已执行 V20261220_01。
-- 影响：不回填个人记录，历史达成由应用据实际记录判定；菜单随有效记录父菜单创建。
-- 重跑：Flyway 事务执行一次，失败回滚，排除冲突后重试。
-- 执行：通过独立 Flyway 迁移，验证用户与徽章唯一、日事实按账号隔离、菜单双端可见。
CREATE TABLE user_achievement (
  id BIGINT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  badge_code VARCHAR(32) COLLATE "C" NOT NULL,
  account_key VARCHAR(128) COLLATE "C",
  progress INTEGER NOT NULL,
  checked_at TIMESTAMP WITHOUT TIME ZONE NOT NULL,
  tracking_since DATE,
  reached_on DATE,
  unlocked_at TIMESTAMP WITHOUT TIME ZONE,
  seen_at TIMESTAMP WITHOUT TIME ZONE,
  create_user BIGINT NOT NULL,
  create_time TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_user BIGINT NOT NULL,
  update_time TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  is_deleted SMALLINT NOT NULL DEFAULT 0,
  CONSTRAINT uk_user_achievement_badge UNIQUE (user_id, badge_code),
  CONSTRAINT ck_user_achievement_code CHECK (BTRIM(badge_code) <> ''),
  CONSTRAINT ck_user_achievement_progress CHECK (progress >= 0),
  CONSTRAINT ck_user_achievement_unlock CHECK (unlocked_at IS NOT NULL OR (reached_on IS NULL AND seen_at IS NULL)),
  CONSTRAINT ck_user_achievement_deleted CHECK (is_deleted IN (0, 1))
);
COMMENT ON TABLE user_achievement IS '成就图鉴，个人进度与永久授予记录';
COMMENT ON COLUMN user_achievement.id IS '成就记录 ID，由应用生成雪花 ID';
COMMENT ON COLUMN user_achievement.user_id IS '所属用户 ID';
COMMENT ON COLUMN user_achievement.badge_code IS '系统预设徽章稳定编码，保留前导零';
COMMENT ON COLUMN user_achievement.account_key IS '第三方进度所属账号标识，本地统计为空，不存凭据';
COMMENT ON COLUMN user_achievement.progress IS '已确认的进度值，单位由徽章定义，授予后保留';
COMMENT ON COLUMN user_achievement.checked_at IS '最近一次采纳的进度计算时间';
COMMENT ON COLUMN user_achievement.tracking_since IS '可核实的外部统计起始日，未提供或不适用时为空';
COMMENT ON COLUMN user_achievement.reached_on IS '可证实的最早达成日期，未达成或无法还原日期时为空';
COMMENT ON COLUMN user_achievement.unlocked_at IS '首次授予时间，未授予为空，历史补发与实际达成日期分离';
COMMENT ON COLUMN user_achievement.seen_at IS '首次标为已读的时间，未授予或未读时为空';
COMMENT ON COLUMN user_achievement.create_user IS '创建时所属用户 ID';
COMMENT ON COLUMN user_achievement.create_time IS '创建时间';
COMMENT ON COLUMN user_achievement.update_user IS '更新时所属用户 ID';
COMMENT ON COLUMN user_achievement.update_time IS '最近更新时间';
COMMENT ON COLUMN user_achievement.is_deleted IS '逻辑删除，0 未删除、1 已删除';
COMMENT ON CONSTRAINT uk_user_achievement_badge ON user_achievement IS '用户与徽章唯一，换绑或重新达标不重复授予';
COMMENT ON CONSTRAINT ck_user_achievement_code ON user_achievement IS '徽章编码不得为空白';
COMMENT ON CONSTRAINT ck_user_achievement_progress ON user_achievement IS '只保留非负进度';
COMMENT ON CONSTRAINT ck_user_achievement_unlock ON user_achievement IS '未解锁时不能设置达成日或已读时间';
COMMENT ON CONSTRAINT ck_user_achievement_deleted ON user_achievement IS '限制逻辑删除标记';

CREATE TABLE achievement_day (
  id BIGINT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  platform VARCHAR(32) COLLATE "C" NOT NULL,
  account_key VARCHAR(128) COLLATE "C" NOT NULL,
  activity_date DATE NOT NULL,
  activity_count INTEGER NOT NULL,
  create_user BIGINT NOT NULL,
  create_time TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_user BIGINT NOT NULL,
  update_time TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  is_deleted SMALLINT NOT NULL DEFAULT 0,
  CONSTRAINT uk_achievement_day_source UNIQUE (user_id, platform, account_key, activity_date),
  CONSTRAINT ck_achievement_day_source CHECK (BTRIM(platform) <> '' AND BTRIM(account_key) <> ''),
  CONSTRAINT ck_achievement_day_count CHECK (activity_count > 0),
  CONSTRAINT ck_achievement_day_deleted CHECK (is_deleted IN (0, 1))
);
COMMENT ON TABLE achievement_day IS '成就判定用第三方逐日事实，只存有证据的日期';
COMMENT ON COLUMN achievement_day.id IS '日记录 ID，由应用生成雪花 ID';
COMMENT ON COLUMN achievement_day.user_id IS '所属用户 ID';
COMMENT ON COLUMN achievement_day.platform IS '平台指标标识，区分 GitHub 代码提交与贡献等不同口径';
COMMENT ON COLUMN achievement_day.account_key IS '绑定账号标识，隔离不同账号的历史，不存凭据';
COMMENT ON COLUMN achievement_day.activity_date IS '活动所属日期';
COMMENT ON COLUMN achievement_day.activity_count IS '该日已确认的最高次数，仅统计是否完成时取 1';
COMMENT ON COLUMN achievement_day.create_user IS '创建时所属用户 ID';
COMMENT ON COLUMN achievement_day.create_time IS '创建时间';
COMMENT ON COLUMN achievement_day.update_user IS '更新时所属用户 ID';
COMMENT ON COLUMN achievement_day.update_time IS '最近更新时间';
COMMENT ON COLUMN achievement_day.is_deleted IS '逻辑删除，0 未删除、1 已删除';
COMMENT ON CONSTRAINT uk_achievement_day_source ON achievement_day IS '按用户、平台指标、账号和日期去重及查询日历';
COMMENT ON CONSTRAINT ck_achievement_day_source ON achievement_day IS '指标与账号不可为空白';
COMMENT ON CONSTRAINT ck_achievement_day_count ON achievement_day IS '只登记有记录的日期';
COMMENT ON CONSTRAINT ck_achievement_day_deleted ON achievement_day IS '限制逻辑删除标记';

INSERT INTO sys_menu (id, parent_id, name, path, component, meta, icon_color, sort_order, visible_clients, is_deleted, create_time, update_time)
SELECT 1513, parent.id, 'Achievement', '/record/achievement', 'my-hub/achievement/index',
  '{"icon":"ph:trophy-duotone","title":"成就图鉴","backTop":false}', '#C17A19', 10, 3, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM sys_menu AS parent
WHERE parent.path = '/record' AND parent.is_deleted = 0;
