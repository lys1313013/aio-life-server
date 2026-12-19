-- 目的：按项目、任务、步骤重建任务看板，替换数据库图谱中的任务关联。
-- 前置：PostgreSQL 18+，已执行至 V20261218_02，停用旧任务读写和导出，确认可丢弃旧任务数据。
-- 影响：删除 task_column、task、task_detail 和其中全部数据，不迁移历史任务，不回填新表。
-- 重跑：Flyway 仅执行一次；失败时 PostgreSQL 事务回滚，排除原因后重试，成功后禁止手动重跑。
-- 执行：mvn -f tools/flyway/pom.xml compile flyway:migrate flyway:validate。
-- 验证：核对三张新表为空、阶段与时间约束、有效记录索引、图谱关系和其他业务数据。

DROP TABLE task_detail, task, task_column;

CREATE TABLE "task_project" (
  "id" BIGINT PRIMARY KEY,
  "user_id" BIGINT NOT NULL,
  "name" VARCHAR(40) NOT NULL,
  "icon" VARCHAR(100) COLLATE "C" NOT NULL,
  "color" VARCHAR(7) COLLATE "C" NOT NULL,
  "cover_key" VARCHAR(100) COLLATE "C",
  "version" INTEGER NOT NULL DEFAULT 0,
  "is_deleted" SMALLINT NOT NULL DEFAULT 0,
  "create_user" BIGINT,
  "create_time" TIMESTAMP(0) WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "update_user" BIGINT,
  "update_time" TIMESTAMP(0) WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT ck_task_project_name CHECK (name COLLATE "C" ~ '[^[:space:]]'),
  CONSTRAINT ck_task_project_color CHECK (color ~ '^#[0-9A-Fa-f]{6}$'),
  CONSTRAINT ck_task_project_version CHECK (version >= 0),
  CONSTRAINT ck_task_project_is_deleted CHECK (is_deleted IN (0, 1))
);

COMMENT ON TABLE task_project IS '任务项目，进度由所属有效任务实时统计';
COMMENT ON COLUMN task_project.id IS '项目ID，由应用生成雪花ID';
COMMENT ON COLUMN task_project.user_id IS '所属用户ID，用于用户数据隔离';
COMMENT ON COLUMN task_project.name IS '项目名称，允许同名';
COMMENT ON COLUMN task_project.icon IS '内置项目图标键';
COMMENT ON COLUMN task_project.color IS '项目标识色，格式为#RRGGBB';
COMMENT ON COLUMN task_project.cover_key IS '内置项目插画键，空值表示使用纯色封面';
COMMENT ON COLUMN task_project.version IS '项目版本号，从0开始，每次修改项目递增1';
COMMENT ON COLUMN task_project.is_deleted IS '逻辑删除标记：0=未删除，1=已删除';
COMMENT ON COLUMN task_project.create_user IS '创建人用户ID，未记录时为空';
COMMENT ON COLUMN task_project.create_time IS '项目创建时间，本地时间，精确到秒';
COMMENT ON COLUMN task_project.update_user IS '最后更新人用户ID，未记录时为空';
COMMENT ON COLUMN task_project.update_time IS '项目最后更新时间，本地时间，精确到秒';
COMMENT ON CONSTRAINT task_project_pkey ON task_project IS '唯一标识一个项目';
COMMENT ON CONSTRAINT ck_task_project_name ON task_project IS '项目名称不可为空或仅含空白字符';
COMMENT ON CONSTRAINT ck_task_project_color ON task_project IS '项目标识色使用六位十六进制色值';
COMMENT ON CONSTRAINT ck_task_project_version ON task_project IS '项目版本号不得为负数';
COMMENT ON CONSTRAINT ck_task_project_is_deleted ON task_project IS '限定项目逻辑删除标记为0或1';

CREATE INDEX idx_task_project_user_created ON task_project (user_id, create_time DESC, id DESC) WHERE is_deleted = 0;
COMMENT ON INDEX idx_task_project_user_created IS '按用户查询有效项目，按创建时间和项目ID倒序分页';

CREATE TABLE "task" (
  "id" BIGINT PRIMARY KEY,
  "user_id" BIGINT NOT NULL,
  "project_id" BIGINT,
  "title" VARCHAR(100) NOT NULL,
  "remark" VARCHAR(1000),
  "status" SMALLINT NOT NULL DEFAULT 0,
  "priority" SMALLINT NOT NULL DEFAULT 0,
  "is_starred" SMALLINT NOT NULL DEFAULT 0,
  "planned_date" DATE,
  "start_time" TIMESTAMP(0) WITHOUT TIME ZONE,
  "end_time" TIMESTAMP(0) WITHOUT TIME ZONE,
  "due_date" DATE,
  "completed_at" TIMESTAMP(0) WITHOUT TIME ZONE,
  "cover_key" VARCHAR(100) COLLATE "C",
  "version" INTEGER NOT NULL DEFAULT 0,
  "is_deleted" SMALLINT NOT NULL DEFAULT 0,
  "create_user" BIGINT,
  "create_time" TIMESTAMP(0) WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "update_user" BIGINT,
  "update_time" TIMESTAMP(0) WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT ck_task_title CHECK (title COLLATE "C" ~ '[^[:space:]]'),
  CONSTRAINT ck_task_status CHECK (status IN (0, 1, 2)),
  CONSTRAINT ck_task_priority CHECK (priority IN (0, 1, 2)),
  CONSTRAINT ck_task_is_starred CHECK (is_starred IN (0, 1)),
  CONSTRAINT ck_task_start_time CHECK (
    start_time IS NULL OR (planned_date IS NOT NULL AND start_time::DATE = planned_date)
  ),
  CONSTRAINT ck_task_end_time CHECK (
    end_time IS NULL OR (start_time IS NOT NULL AND end_time::DATE = start_time::DATE AND end_time > start_time)
  ),
  CONSTRAINT ck_task_completed_at CHECK ((status = 2) = (completed_at IS NOT NULL)),
  CONSTRAINT ck_task_version CHECK (version >= 0),
  CONSTRAINT ck_task_is_deleted CHECK (is_deleted IN (0, 1))
);

COMMENT ON TABLE task IS '看板任务，可独立存在或归入一个项目';
COMMENT ON COLUMN task.id IS '任务ID，由应用生成雪花ID';
COMMENT ON COLUMN task.user_id IS '所属用户ID，用于用户数据隔离';
COMMENT ON COLUMN task.project_id IS '所属项目ID，关联本人有效的task_project.id，空值表示独立任务';
COMMENT ON COLUMN task.title IS '任务标题';
COMMENT ON COLUMN task.remark IS '任务备注，未填写时为空';
COMMENT ON COLUMN task.status IS '任务阶段：0=待开始，1=进行中，2=已完成';
COMMENT ON COLUMN task.priority IS '任务优先级：0=普通，1=中，2=高';
COMMENT ON COLUMN task.is_starred IS '关注标记：0=未关注，1=已关注';
COMMENT ON COLUMN task.planned_date IS '本地计划日期，空值表示未排期';
COMMENT ON COLUMN task.start_time IS '计划开始时间，本地时间，精确到秒，未指定时为空';
COMMENT ON COLUMN task.end_time IS '计划结束时间，本地时间，精确到秒，未指定时为空';
COMMENT ON COLUMN task.due_date IS '本地截止日期，独立于排期，空值表示无截止日';
COMMENT ON COLUMN task.completed_at IS '最近一次进入已完成阶段的本地时间，精确到秒，未完成时为空';
COMMENT ON COLUMN task.cover_key IS '任务卡片内置插画键，空值表示不显示插画';
COMMENT ON COLUMN task.version IS '任务版本号，从0开始，每次修改任务或其步骤递增1，项目解绑也递增';
COMMENT ON COLUMN task.is_deleted IS '逻辑删除标记：0=未删除，1=已删除';
COMMENT ON COLUMN task.create_user IS '创建人用户ID，未记录时为空';
COMMENT ON COLUMN task.create_time IS '任务创建时间，本地时间，精确到秒';
COMMENT ON COLUMN task.update_user IS '最后更新人用户ID，未记录时为空';
COMMENT ON COLUMN task.update_time IS '任务最后更新时间，本地时间，精确到秒';
COMMENT ON CONSTRAINT task_pkey ON task IS '唯一标识一项任务';
COMMENT ON CONSTRAINT ck_task_title ON task IS '任务标题不可为空或仅含空白字符';
COMMENT ON CONSTRAINT ck_task_status ON task IS '任务阶段限定为待开始、进行中或已完成';
COMMENT ON CONSTRAINT ck_task_priority ON task IS '优先级限定为普通、中或高';
COMMENT ON CONSTRAINT ck_task_is_starred ON task IS '关注标记限定为0或1';
COMMENT ON CONSTRAINT ck_task_start_time ON task IS '计划开始时间只能落在已指定的计划日';
COMMENT ON CONSTRAINT ck_task_end_time ON task IS '计划结束时间必须晚于开始时间且在同一天';
COMMENT ON CONSTRAINT ck_task_completed_at ON task IS '已完成的任务必须记录完成时间，其他阶段必须为空';
COMMENT ON CONSTRAINT ck_task_version ON task IS '任务版本号不得为负数';
COMMENT ON CONSTRAINT ck_task_is_deleted ON task IS '限定任务逻辑删除标记为0或1';

CREATE INDEX idx_task_user_created ON task (user_id, create_time DESC, id DESC) WHERE is_deleted = 0;
COMMENT ON INDEX idx_task_user_created IS '按用户读取全部有效任务，按创建时间和任务ID倒序分页';
CREATE INDEX idx_task_user_project_status ON task (user_id, project_id, status) WHERE is_deleted = 0;
COMMENT ON INDEX idx_task_user_project_status IS '按用户和项目统计有效任务总数与已完成数，支持删除项目时解绑任务';
CREATE INDEX idx_task_user_watched ON task (user_id, priority DESC, create_time DESC, id DESC)
  WHERE is_deleted = 0 AND is_starred = 1 AND status <> 2;
COMMENT ON INDEX idx_task_user_watched IS '首页按用户读取已关注的未完成任务，优先级相同时按创建时间和任务ID倒序';

CREATE TABLE "task_step" (
  "id" BIGINT PRIMARY KEY,
  "user_id" BIGINT NOT NULL,
  "task_id" BIGINT NOT NULL,
  "title" VARCHAR(100) NOT NULL,
  "is_completed" SMALLINT NOT NULL DEFAULT 0,
  "sort_order" INTEGER NOT NULL DEFAULT 0,
  "is_deleted" SMALLINT NOT NULL DEFAULT 0,
  "create_user" BIGINT,
  "create_time" TIMESTAMP(0) WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "update_user" BIGINT,
  "update_time" TIMESTAMP(0) WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT ck_task_step_title CHECK (title COLLATE "C" ~ '[^[:space:]]'),
  CONSTRAINT ck_task_step_is_completed CHECK (is_completed IN (0, 1)),
  CONSTRAINT ck_task_step_is_deleted CHECK (is_deleted IN (0, 1))
);

COMMENT ON TABLE task_step IS '任务步骤，勾选状态独立于任务阶段';
COMMENT ON COLUMN task_step.id IS '步骤ID，由应用生成雪花ID';
COMMENT ON COLUMN task_step.user_id IS '所属用户ID，须与所属任务一致';
COMMENT ON COLUMN task_step.task_id IS '所属任务ID，关联本人有效的task.id';
COMMENT ON COLUMN task_step.title IS '步骤标题';
COMMENT ON COLUMN task_step.is_completed IS '步骤完成标记：0=未完成，1=已完成';
COMMENT ON COLUMN task_step.sort_order IS '任务内步骤顺序，数值小的在前，同值时按步骤ID升序';
COMMENT ON COLUMN task_step.is_deleted IS '逻辑删除标记：0=未删除，1=已删除';
COMMENT ON COLUMN task_step.create_user IS '创建人用户ID，未记录时为空';
COMMENT ON COLUMN task_step.create_time IS '步骤创建时间，本地时间，精确到秒';
COMMENT ON COLUMN task_step.update_user IS '最后更新人用户ID，未记录时为空';
COMMENT ON COLUMN task_step.update_time IS '步骤最后更新时间，本地时间，精确到秒';
COMMENT ON CONSTRAINT task_step_pkey ON task_step IS '唯一标识一个任务步骤';
COMMENT ON CONSTRAINT ck_task_step_title ON task_step IS '步骤标题不可为空或仅含空白字符';
COMMENT ON CONSTRAINT ck_task_step_is_completed ON task_step IS '步骤完成标记限定为0或1';
COMMENT ON CONSTRAINT ck_task_step_is_deleted ON task_step IS '限定步骤逻辑删除标记为0或1';

CREATE INDEX idx_task_step_user_task_order ON task_step (user_id, task_id, sort_order, id) WHERE is_deleted = 0;
COMMENT ON INDEX idx_task_step_user_task_order IS '按用户和所属任务读取有效步骤，按步骤顺序和步骤ID升序';

-- 沿用任务到所属用户的关系，替换已移除表的图谱定义。
DELETE FROM query_schema_relation
WHERE source_table IN ('task_column', 'task_detail') OR target_table IN ('task_column', 'task_detail');

INSERT INTO query_schema_relation
  (id, source_table, target_table, relation_key, display_name, relation_kind, cardinality,
   column_mapping, conditions, description)
VALUES
  (230000000000000114, 'task', 'task_project', 'project_id_task_project', '所属项目', 'reference', 'N:0..1',
   '[{"sourceColumn":"project_id","targetColumn":"id"},{"sourceColumn":"user_id","targetColumn":"user_id"}]'::JSONB,
   '[{"side":"target","column":"is_deleted","operator":"eq","value":"0"}]'::JSONB, '仅关联本人有效项目，独立任务的项目ID为空。'),
  (230000000000000115, 'task_step', 'task', 'task_id_task', '所属任务', 'reference', 'N:1',
   '[{"sourceColumn":"task_id","targetColumn":"id"},{"sourceColumn":"user_id","targetColumn":"user_id"}]'::JSONB,
   '[{"side":"target","column":"is_deleted","operator":"eq","value":"0"}]'::JSONB, '步骤归属本人的有效任务。'),
  (230000000000000116, 'task_project', 'sys_user', 'user_id_sys_user', '所属用户', 'owner', 'N:1',
   '[{"sourceColumn":"user_id","targetColumn":"id"}]'::JSONB, '[]'::JSONB, '项目的所属用户。'),
  (230000000000000117, 'task_step', 'sys_user', 'user_id_sys_user', '所属用户', 'owner', 'N:1',
   '[{"sourceColumn":"user_id","targetColumn":"id"}]'::JSONB, '[]'::JSONB, '步骤的所属用户。');
