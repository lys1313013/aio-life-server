-- 目的：按次保存登录账号变更，按北京时间自然年统计本人修改次数。
-- 前置：PostgreSQL 18+，执行至 V20261217_01，切换期间停止旧版账号写入。
-- 影响：按原年度次数逐条迁入，无法还原的账号和时间留空，仅清除 sys_user.extra_data 中的 usernameChange，保留其他属性。
-- 重跑：Flyway 仅执行一次，遇到无效改名计数整笔回滚，核实处理后重试。
-- 执行：mvn -f tools/flyway/pom.xml compile flyway:migrate flyway:validate。
-- 验证：核对原账号、其他扩展属性及年度次数不变，检查新记录明细约束和用户年度索引。

LOCK TABLE sys_user IN SHARE ROW EXCLUSIVE MODE;

DO $$
BEGIN
  IF EXISTS (
    SELECT 1 FROM sys_user
    WHERE extra_data ? 'usernameChange' AND (
      (extra_data -> 'usernameChange') IS DISTINCT FROM jsonb_build_object(
        'year', (extra_data #>> '{usernameChange,year}')::INTEGER,
        'count', (extra_data #>> '{usernameChange,count}')::INTEGER
      )
      OR COALESCE((extra_data #>> '{usernameChange,year}')::INTEGER, 0) NOT BETWEEN 1 AND 9999
      OR COALESCE((extra_data #>> '{usernameChange,count}')::INTEGER, -1) NOT BETWEEN 0 AND 2
    )
  ) THEN
    RAISE EXCEPTION '用户扩展属性中的改名计数无效，请核实后再迁移';
  END IF;
END $$;

CREATE TABLE username_change_log (
  id BIGINT PRIMARY KEY,
  user_id BIGINT NOT NULL,
  old_username VARCHAR(50),
  new_username VARCHAR(50),
  create_user BIGINT NOT NULL,
  change_year INTEGER NOT NULL,
  change_time TIMESTAMP WITHOUT TIME ZONE,
  CONSTRAINT ck_username_change_log_details CHECK (
    (id < 0 AND create_user = user_id AND old_username IS NULL AND new_username IS NULL AND change_time IS NULL)
    OR (id > 0 AND old_username IS NOT NULL AND new_username IS NOT NULL AND old_username <> new_username
        AND change_time IS NOT NULL AND change_year = EXTRACT(YEAR FROM change_time))
  )
);

COMMENT ON TABLE username_change_log IS '登录账号变更记录，每次成功修改一条，注销时随所属用户清理';
COMMENT ON COLUMN username_change_log.id IS '变更记录ID，新记录由应用生成雪花ID，历史次数迁入时按序分配负数';
COMMENT ON COLUMN username_change_log.user_id IS '被修改登录账号的用户ID';
COMMENT ON COLUMN username_change_log.old_username IS '修改前的登录账号，仅迁入的历史次数为空';
COMMENT ON COLUMN username_change_log.new_username IS '修改后的登录账号，仅迁入的历史次数为空';
COMMENT ON COLUMN username_change_log.create_user IS '操作人用户ID，与所属用户相同时计入自助修改次数';
COMMENT ON COLUMN username_change_log.change_year IS '修改所属的北京时间自然年，历史次数仅能确定年份';
COMMENT ON COLUMN username_change_log.change_time IS '修改时间，北京时间，精确到微秒，仅迁入的历史次数为空';
COMMENT ON CONSTRAINT username_change_log_pkey ON username_change_log IS '唯一标识一次账号修改';
COMMENT ON CONSTRAINT ck_username_change_log_details ON username_change_log IS '新记录必须有不同的前后账号及对应年份的时间，仅历史自助修改次数允许缺少明细';

CREATE INDEX idx_username_change_log_user_year ON username_change_log (user_id, change_year);
COMMENT ON INDEX idx_username_change_log_user_year IS '按所属用户清理记录，按用户和自然年统计自助修改次数';

INSERT INTO username_change_log (id, user_id, create_user, change_year)
SELECT -ROW_NUMBER() OVER (ORDER BY u.id, n), u.id, u.id, (u.extra_data #>> '{usernameChange,year}')::INTEGER
FROM sys_user AS u
CROSS JOIN LATERAL generate_series(1, (u.extra_data #>> '{usernameChange,count}')::INTEGER) AS n;

UPDATE sys_user
SET extra_data = extra_data - 'usernameChange'
WHERE extra_data ? 'usernameChange';

COMMENT ON COLUMN sys_user.extra_data IS '用户扩展属性，按业务节点维护，空对象表示暂无补充属性';

INSERT INTO query_schema_relation
  (id, source_table, target_table, relation_key, display_name, relation_kind, cardinality,
   column_mapping, conditions, description)
VALUES
  (230000000000000113, 'username_change_log', 'sys_user', 'user_id_sys_user', '所属用户', 'owner', 'N:1',
   '[{"sourceColumn":"user_id","targetColumn":"id"}]'::JSONB, '[]'::JSONB, '被修改登录账号的用户。');
