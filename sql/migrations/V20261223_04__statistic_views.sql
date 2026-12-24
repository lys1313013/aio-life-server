-- 目的：独立管理统计视图草稿和已发布定义，向管理员提供 Web 配置入口。
-- 前置：PostgreSQL 18+，已执行 V20261223_03。没有 AI 接入父菜单时不创建孤立入口。
-- 影响：新增表及七个可编辑预设，不修改任何个人记录。
-- 重跑：由 Flyway 版本防重，冲突时整笔回滚，核对菜单及标识冲突后再试。
-- 执行：mvn -f tools/flyway/pom.xml compile flyway:migrate
SET LOCAL lock_timeout = '5s';
CREATE TABLE statistic_view (
    id BIGINT PRIMARY KEY,
    code VARCHAR(48) NOT NULL,
    draft JSONB NOT NULL,
    published JSONB,
    enabled SMALLINT NOT NULL DEFAULT 0,
    revision INTEGER NOT NULL DEFAULT 1,
    create_user BIGINT,
    create_time TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_user BIGINT,
    update_time TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    is_deleted SMALLINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_statistic_view_code CHECK (code ~ '^[a-z][a-z0-9_]{1,47}$'),
    CONSTRAINT ck_statistic_view_definition CHECK (
        jsonb_typeof(draft) = 'object' AND (draft->>'code') IS NOT DISTINCT FROM code
        AND (published IS NULL OR (jsonb_typeof(published) = 'object' AND (published->>'code') IS NOT DISTINCT FROM code))),
    CONSTRAINT ck_statistic_view_status CHECK (revision > 0 AND is_deleted IN (0,1)
        AND (enabled = 0 OR (enabled = 1 AND published IS NOT NULL)))
);
COMMENT ON TABLE statistic_view IS '管理员维护的统计视图及发布快照';
COMMENT ON COLUMN statistic_view.id IS '视图 ID，应用生成雪花 ID';
COMMENT ON COLUMN statistic_view.code IS '全局统计视图标识符，创建后不可修改';
COMMENT ON COLUMN statistic_view.draft IS '草稿定义，保存不影响已发布版本';
COMMENT ON COLUMN statistic_view.published IS '最近一次完整发布定义，尚未发布时为空';
COMMENT ON COLUMN statistic_view.enabled IS '上架标记，0 不可用、1 用户可使用';
COMMENT ON COLUMN statistic_view.revision IS '管理修订号，从 1 开始，每次写入增加 1';
COMMENT ON COLUMN statistic_view.create_user IS '创建管理员 ID，系统预设为空';
COMMENT ON COLUMN statistic_view.create_time IS '创建时间';
COMMENT ON COLUMN statistic_view.update_user IS '更新管理员 ID，系统预设为空';
COMMENT ON COLUMN statistic_view.update_time IS '更新时间';
COMMENT ON COLUMN statistic_view.is_deleted IS '逻辑删除标记，0 正常、1 已删除';
COMMENT ON CONSTRAINT ck_statistic_view_code ON statistic_view IS '标识符以小写字母开头，长度 2 至 48';
COMMENT ON CONSTRAINT ck_statistic_view_definition ON statistic_view IS '草稿和发布定义必须为同一标识符的对象';
COMMENT ON CONSTRAINT ck_statistic_view_status ON statistic_view IS '修订号为正数，只有已发布记录可上架';
CREATE UNIQUE INDEX uk_statistic_view_code ON statistic_view(code);
COMMENT ON INDEX uk_statistic_view_code IS '统计视图标识符全局唯一，不复用历史标识符';

INSERT INTO sys_menu(id, parent_id, name, path, component, meta, roles, sort_order, visible_clients, is_deleted, create_time, update_time)
SELECT 2308, parent.id, 'StatisticViews', '/query/views', 'data-query/views/index',
  '{"title":"统计视图","icon":"lucide:table-properties","authority":["admin"],"keepAlive":false}',
  'admin', 5, 1, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM sys_menu parent WHERE parent.id = 2300 AND parent.is_deleted = 0;

WITH presets(id, definition) AS (VALUES
  (261223040000000001, '{
  "code": "time_activity",
  "name": "时迹",
  "source": "time_record",
  "dateField": "date",
  "relations": ["category"],
  "fields": [
    {"code": "duration", "name": "时长", "unit": "分钟", "functions": ["sum", "avg", "max", "min"], "filterable": true},
    {"code": "category", "name": "分类", "unit": "", "functions": [], "filterable": true},
    {"code": "startMinute", "name": "开始分钟", "unit": "分钟", "functions": [], "filterable": true},
    {"code": "endMinute", "name": "结束分钟", "unit": "分钟", "functions": [], "filterable": true},
    {"code": "records", "name": "记录数", "unit": "条", "functions": ["count"], "filterable": false},
    {"code": "days", "name": "记录天数", "unit": "天", "functions": ["distinct"], "filterable": false}
  ],
  "filters": []
}'::jsonb),
  (261223040000000002, '{
  "code": "exercise_activity",
  "name": "运动",
  "source": "exercise_record",
  "dateField": "exerciseDate",
  "relations": ["exerciseType"],
  "fields": [
    {"code": "quantity", "name": "运动数量", "unit": "个", "functions": ["sum", "avg", "max", "min"], "filterable": true},
    {"code": "exerciseType", "name": "运动类型", "unit": "", "functions": [], "filterable": true},
    {"code": "records", "name": "记录数", "unit": "条", "functions": ["count"], "filterable": false},
    {"code": "days", "name": "记录天数", "unit": "天", "functions": ["distinct"], "filterable": false}
  ],
  "filters": []
}'::jsonb),
  (261223040000000003, '{
  "code": "finished_books",
  "name": "读完书籍",
  "source": "read_record",
  "dateField": "finishDate",
  "relations": [],
  "fields": [
    {"code": "records", "name": "记录数", "unit": "本", "functions": ["count"], "filterable": false},
    {"code": "days", "name": "记录天数", "unit": "天", "functions": ["distinct"], "filterable": false}
  ],
  "filters": [
    {"field": "type", "operator": "eq", "value": "1"},
    {"field": "status", "operator": "eq", "value": "completed"}
  ]
}'::jsonb),
  (261223040000000004, '{
  "code": "finished_movies",
  "name": "看完影视",
  "source": "movie",
  "dateField": "finishDate",
  "relations": [],
  "fields": [
    {"code": "type", "name": "影视类型", "unit": "", "functions": [], "filterable": true},
    {"code": "records", "name": "记录数", "unit": "部", "functions": ["count"], "filterable": false},
    {"code": "days", "name": "记录天数", "unit": "天", "functions": ["distinct"], "filterable": false}
  ],
  "filters": [
    {"field": "status", "operator": "eq", "value": "completed"}
  ]
}'::jsonb),
  (261223040000000005, '{
  "code": "income_flow",
  "name": "收入",
  "source": "income",
  "dateField": "incomeDate",
  "relations": ["incomeType"],
  "fields": [
    {"code": "amount", "name": "税前金额", "unit": "元", "functions": ["sum", "avg", "max", "min"], "filterable": true},
    {"code": "net", "name": "税后金额", "unit": "元", "functions": ["sum", "avg", "max", "min"], "filterable": true},
    {"code": "incomeType", "name": "收入类型", "unit": "", "functions": [], "filterable": true},
    {"code": "records", "name": "记录数", "unit": "条", "functions": ["count"], "filterable": false},
    {"code": "days", "name": "记录天数", "unit": "天", "functions": ["distinct"], "filterable": false}
  ],
  "filters": []
}'::jsonb),
  (261223040000000006, '{
  "code": "expense_flow",
  "name": "支出",
  "source": "expense",
  "dateField": "expenseTime",
  "relations": ["expenseType",
 "payment"],
  "fields": [
    {"code": "amount", "name": "记账金额", "unit": "元", "functions": ["sum", "avg", "max", "min"], "filterable": true},
    {"code": "expenseType", "name": "支出类型", "unit": "", "functions": [], "filterable": true},
    {"code": "payment", "name": "支付方式", "unit": "", "functions": [], "filterable": true},
    {"code": "records", "name": "记录数", "unit": "条", "functions": ["count"], "filterable": false},
    {"code": "days", "name": "记录天数", "unit": "天", "functions": ["distinct"], "filterable": false}
  ],
  "filters": []
}'::jsonb),
  (261223040000000007, '{
  "code": "events",
  "name": "活动",
  "source": "event_record",
  "dateField": "eventDate",
  "relations": [],
  "fields": [
    {"code": "minutes", "name": "活动时长", "unit": "分钟", "functions": ["sum", "avg", "max", "min"], "filterable": true},
    {"code": "price", "name": "票价", "unit": "元", "functions": ["sum", "avg", "max", "min"], "filterable": true},
    {"code": "eventType", "name": "活动类型", "unit": "", "functions": [], "filterable": true},
    {"code": "city", "name": "城市", "unit": "", "functions": [], "filterable": true},
    {"code": "records", "name": "记录数", "unit": "条", "functions": ["count"], "filterable": false},
    {"code": "days", "name": "记录天数", "unit": "天", "functions": ["distinct"], "filterable": false}
  ],
  "filters": []
}'::jsonb)
)
INSERT INTO statistic_view (id, code, draft, published, enabled)
SELECT id, definition->>'code', definition, definition, 1 FROM presets;
