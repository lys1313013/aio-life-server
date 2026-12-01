# Neo4j 数据迁移

## 人物学校字段拆分

`Person` 节点新增六个可选字符串属性，对应小学 `primarySchool`、初中 `juniorHighSchool`、高中 `highSchool`、本科 `undergraduateSchool`、硕士 `mastersSchool` 和博士 `doctoralSchool`。人物新增、编辑、详情和档案导出使用这些字段。

升级已有图谱时，备份目标 Neo4j 数据库并暂停应用对它的写入。在部署新版服务和客户端前，使用目标数据库的连接参数执行：

```bash
cypher-shell -a "$NEO4J_URI" -u "$NEO4J_USERNAME" -d "$NEO4J_DATABASE" \
  -f neo4j/migrations/V20261119_01__split_person_school.cypher
```

脚本将原 `school` 原样移入 `undergraduateSchool`，再删除旧属性。原值与已有本科值相同也可迁移。如果两者不同，脚本保留这条节点的两个值并计入 `conflicts`。遇到冲突时，确认两个值后处理对应节点并重跑脚本。只有 `conflicts` 为 0，且下列查询确认 `remaining` 为 0 时，才切换到新版服务。

```cypher
MATCH (person:Person)
WHERE person.school IS NOT NULL
RETURN count(person) AS remaining;
```

脚本可以重复执行。新建的图谱直接使用新版应用。

## 人物关联高校目录

启用关系图谱的库需要执行 `V20261201_01__link_person_universities.cypher`。脚本建立 `University.id` 唯一约束。图节点 ID 引用 PostgreSQL `university.id`，按字符串保存。就读关系 `(:Person)-[:STUDIED_AT {stage}]->(:University)` 的学段为 `UNDERGRADUATE`、`MASTERS` 或 `DOCTORAL`。

已有图谱先完成上面的学校字段拆分。确认目标 PostgreSQL 已包含高校目录，备份目标 Neo4j 并暂停图谱写入。安装 `psql`、`cypher-shell` 和 Python 3，在后端仓库执行：

```bash
# PostgreSQL 使用 PGHOST、PGPORT、PGDATABASE、PGUSER 等 libpq 配置。
# Neo4j 使用 NEO4J_ADDRESS、NEO4J_DATABASE、NEO4J_USERNAME、NEO4J_PASSWORD。
python3 neo4j/migrations/migrate_person_universities.py
```

迁移只读取 PostgreSQL 中有效且名称唯一的高校。现有本科、硕士和博士文本去除首尾空格后按全名匹配，已有学段关联跳过。输出 `linked` 为本次建立的学段关联数，`unmatched` 为未匹配的学段数（含简称、重名或不在目录的学校）。未匹配的文字保留，可在人物编辑时选定目录高校。新图谱同样通过此命令初始化约束。脚本可在切换新版前重跑。

## 人物公司经历

`Person.companies` 保存公司经历的有序 JSON 数组。每条记录包含公司名称 `name`、是否至今 `ongoing` 及可选的 `startDate`、`endDate`，日期使用 `yyyy-MM-dd`。人物档案导出在「公司经历」列保留完整数组。

升级已有图谱时，在备份目标 Neo4j 数据库后执行以下命令。脚本只初始化缺失属性，输出本次初始化的人物数 `initialized`，可重复执行。

```bash
cypher-shell -a "$NEO4J_URI" -u "$NEO4J_USERNAME" -d "$NEO4J_DATABASE" \
  -f neo4j/migrations/V20261201_02__add_person_companies.cypher
```

随后暂停应用写入，使用安装了 Neo4j Python 驱动（`python3 -m pip install neo4j`）的 Python 环境执行：

```bash
# 使用 NEO4J_URI、NEO4J_DATABASE、NEO4J_USERNAME、NEO4J_PASSWORD。
python3 neo4j/migrations/V20261201_03__add_person_company_ongoing.py
```

迁移只补齐缺失的 `ongoing`。旧记录有开始日期、无结束日期时沿用旧界面的「至今」显示，其余记录补 `false`。旧数据中主动选择「至今」和仅填写开始日期的记录已经无法区分。脚本在一个事务中完成，输出更新的人物数 `updated`，可重复执行。
