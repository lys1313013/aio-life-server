# AIO Life Server

本仓库使用 Java 21、Spring Boot 和 Maven。版本以 [pom.xml](pom.xml) 为准，环境准备与服务入口见 [README](README.md)。遵守[主仓库规范](../AGENTS.md)，独立克隆时参阅[在线规范](https://github.com/lys1313013/aio-life/blob/main/AGENTS.md)和[文档目录](https://github.com/lys1313013/aio-life/tree/main/docs)。

## 工作范围

- 遵循主仓库[测试时机](../AGENTS.md#测试时机)。用户明确指定时按其要求执行。纯文档只检查差异和引用。范围小、风险低且结果明确的改动，默认只审阅相关代码与差异。
- 改动范围较大、涉及复杂交互、核心业务逻辑或跨模块联动，或对实现结果没有把握时，必须在交付或提交前主动进行针对性测试，必要时实际验收。按风险选择相关单元或集成测试，覆盖受影响的业务规则、接口契约和权限边界。涉及迁移时按[隔离验证](#隔离验证)执行。
- 常规自动化测试、Flyway 隔离验证和构建交给推送后的 [GitHub Actions](.github/workflows/docker-publish.yml)。实际迁移仍遵循[目标库迁移](#目标库迁移)的授权与预检要求。
- 默认中文沟通。系统尚未正式上线，只维护当前结构和接口契约，不保留旧数据格式、旧客户端、旧参数或旧缓存的兼容分支。结构变更必须提供已有库可执行的增量，同步实体及 Web、移动端调用方。
- 保留未提交修改。用户要求提交或推送且未指定分支时，默认目标为 `main`。只要求提交时不推送。仅在明确要求时创建分支或 Pull Request。
- 多仓库推送必须使用[统一推送与联合检查](../docs/API参数规范.md#本地统一推送与联合检查)，不得分别手推。凭据、Token、证书及签名文件不得提交。

## 推送后打包检查

- 单仓和统一推送都必须按实际推送的后端完整 SHA 和目标分支或标签，跟踪 [docker-publish.yml](.github/workflows/docker-publish.yml) 对应的 GitHub Actions 运行至结束。只有工作流和 `Build & Push Docker Image` 作业均成功，才能报告打包发布成功。交付时附提交 SHA、运行链接和结果，部署状态单独核实。
- 失败时主动查看失败步骤和日志。临时环境故障可重跑失败作业。代码、测试或构建配置问题自动修复根因，按需最小复验，在原推送授权范围内提交并推送相关修复，跟踪新 SHA 直至成功。多仓推送继续走统一入口。不得跳过检查或降低断言标准。
- 未触发、取消或跳过时查明原因，不能视为成功。遇到权限、外部服务或超出授权范围等无法自行解决的阻塞，明确报告阻塞原因、已尝试的处理和未验证项，避免无效重复推送。

## 模块与依赖

源码位于 [src/main/java/top/aiolife](src/main/java/top/aiolife)，按业务领域组织。沿用目标模块的分层，代码和测试使用显式 import 与简单类名。

- 应用和 Flyway 工具的 Java 源码按 [Spotless 与 Checkstyle](README.md#java-代码规范) 统一处理。使用 Palantir Java Format，控制语句加大括号，普通和静态导入均禁止通配符。按主仓库测试时机选择检查，`./lint.sh` 只检查，`./lint.sh --fix` 会格式化整个仓库的 Java 源码，避免改动无关工作。
- `api/` 放 REST Controller，`service/` 和 `service/impl/` 处理业务与事务，`mapper/` 负责持久化。`pojo/` 区分 entity、req、query、dto 和 vo，`convertor/` 维护 MapStruct 转换器，业务 MCP 工具放对应模块的 `mcp/`。
- `core` 不依赖业务模块的实体、Mapper 或服务。公共 Redis 封装放在 `core/redis`。`CoreDependencyArchitectureTest` 同时检查源码 import 与编译后的依赖，覆盖全限定类名引用、Controller 直接依赖 `StpUtil` 和持久层外拼装 Wrapper SQL。
- 系统菜单权威读取由 `system/service/MenuAccessReader` 负责。二级锁菜单解析和业务映射由 `sso/service/SecondaryLockMenuResolver`、`SecondaryLockPolicy` 负责。这些授权读取直接查当前数据，禁止增加本地或 Redis 缓存。
- LLM 会话、消息和模型密钥业务已移除，不恢复相关接口、表、实体或 Mapper。
- 同名类或内部类型遮蔽时保留必要的全限定类名，不改变类型绑定。SpEL、AOP 切点、反射及 MapStruct `expression` 等字符串按框架要求写类名，不能按 Java import 规则批量替换。

## API 与鉴权

### HTTP 契约

- 接口尽量采用 RESTful 风格，资源、URL、方法语义、错误模型和禁则遵守[接口架构规范](../docs/接口架构规范.md)。查询使用 GET 参数，不发 GET 请求体。异常不主动捕捉，交由全局 `@RestControllerAdvice` 处理。
- 业务 JSON 响应统一使用 `ApiResponse<T>`。成功为 `{ code: 0, message: null, data: ... }`，`data` 可为对象、数组、标量或 `null`。检查整数成功码，HTTP 200 不代表业务成功。
- [文件预览和下载](src/main/java/top/aiolife/record/api/SysFileController.java)、[导出文件下载](src/main/java/top/aiolife/export/api/ExportController.java)成功时直接写入文件流，按接口设置响应头，不套 JSON 包装。上传、创建导出任务等 JSON 接口仍遵循业务响应契约。
- 内部雪花 ID 使用 `Long`，对外 ID 始终为字符串。未覆盖序列化器的 `Long/long` 输出字符串，`Integer/int` 输出数字。`PageResp.total` 保留 `Long + CountSerializer`，返回数字或 `null`。
- 业务实际数量（卡面使用数、会员及衣柜统计、消息未读数等）用 `Integer`，从 `long` 转换时在响应边界用 `Math.toIntExact()`，禁止静默截断。
- 路径 ID 显式必填，参数的必填性、可空性和范围以有效校验为准。按[分页与筛选契约](../docs/API参数规范.md#分页与筛选)区分页码与业务游标，校验每个接口的每页上限。请求 DTO、GET 查询参数或 Controller 返回 VO 变更后，按[契约生成与验证](../docs/API参数规范.md#契约生成与验证)同步检查两端类型与字段白名单，不手改生成文件。
- 注释用 JavaDoc。对外接口 `@Operation(summary = "动作＋业务对象")` 用简短中文，避免只写“新增”“删除”。`description` 仅补日期格式、统计口径、副作用等，不重复通用响应和鉴权。文档随实现维护，不另建静态接口清单。
- [AIO Life API Skill](src/main/resources/skills/aio-life-api/SKILL.md) 是匿名文档接口、MCP 和本地符号链接共用的唯一源文件。仅收录通用调用规则与公开接口信息，禁止写入凭据、私有部署地址、个人业务数据和本机配置。

### 身份与权限

- Sa-Token JWT 使用 `Authorization: Bearer <token>`。默认拦截所有请求，白名单在 `SaTokenConfig` 配置。
- Controller 使用 `@CurrentUserId` 参数注入，不直接调用 `StpUtil`。Service、Guard 可使用登录上下文。
- 保留邮件验证码的单 IP、单邮箱及全局限流，配置入口为 `aio.life.server.auth.code.*`，见[认证限流与可信代理](README.md#认证限流与可信代理)。

### MCP 工具

- `/api/mcp` 使用 `streamable-http`，复用现有认证。`@McpToolProvider` 下的 `@McpTool` 方法只接受零参数或一个 DTO，整个 `arguments` 对象映射为 DTO，不能用单个标量承接字段。
- DTO 字段用 `@McpDescription` 说明，并声明实际需要的 Bean Validation 约束。业务工具复用 Service，登记相应二级锁策略。
- 实现参考 [GoalMcpTools](src/main/java/top/aiolife/record/mcp/GoalMcpTools.java)，协议、分页与工具边界见 [MCP 接口范围](../docs/需求/MCP接口需求方案.md)。

## 持久化与对象映射

### 实体与主键

PostgreSQL 实体统一直接或间接继承 [IdentityEntity](src/main/java/top/aiolife/core/pojo/entity/IdentityEntity.java)。按实际表字段选择基类，避免引入不存在的列。

| 基类 | 适用映射 |
| --- | --- |
| `IdentityEntity` | 提供身份比较，实体通过 `identityKey()` 返回实际主键，按表声明其他字段 |
| [AuditEntity](src/main/java/top/aiolife/core/pojo/entity/AuditEntity.java) | 复用 `createUser`、`createTime`、`updateUser`、`updateTime` |
| [BaseEntity](src/main/java/top/aiolife/core/pojo/entity/BaseEntity.java) | 复用审计字段及标准 `id`、`isDeleted` |

- 雪花主键用 `IdType.ASSIGN_ID`，主键赋值后不得修改。逻辑删除在实体或基类显式标注 `@TableLogic`，`isDeleted` 为 0 表示未删除、1 表示已删除，不依赖全局字段名。
- 仅运行时类型相同且非空主键相同的实体相等，未赋主键时仅自身相等。业务、审计、删除状态不参与比较，哈希值按类型固定。大量数据索引和去重用主键作 Map / Set 的键。
- 实体用 `@Getter`、`@Setter`，按需单独加 `@ToString` 并排除敏感字段。禁止 `@Data` 或 Lombok `@EqualsAndHashCode` 重新生成比较方法。
- DTO / VO 使用值比较时，继承的值对象显式包含父类字段，不套用实体身份规则，不全局屏蔽警告。
- MapStruct Convertor 使用 `@Mapper(builder = @Builder(disableBuilder = true))`，通过 `Mappers.getMapper(...)` 获取 `INSTANCE`。参考 [TimeRecordConvertor](src/main/java/top/aiolife/record/convertor/TimeRecordConvertor.java)。

### 数据库访问规范（强制）

- 关系型业务仅支持 PostgreSQL 18+。禁止创建数据库外键，普通主从和多态关联的引用有效性、用户归属及删除规则均由应用维护。见 [SQL 字段与约束](docs/SQL脚本规范.md#5-字段与约束设计)。
- 生产代码中的 PostgreSQL 业务读写统一使用 MyBatis-Plus / MyBatis Mapper。禁止使用 `JdbcTemplate`、`NamedParameterJdbcTemplate`、`JdbcClient` 或直接 JDBC 连接执行 SQL，联表、加锁及性能优化也不例外。
- 关系图谱的 Neo4j 数据访问沿用 Neo4j 驱动和 Cypher，参考 [UniversityGraphRepository](src/main/java/top/aiolife/relationship/repository/UniversityGraphRepository.java)。同一模块内的 PostgreSQL 读写仍须走 Mapper。
- 普通单表操作优先用 `BaseMapper<Entity>` 和类型安全的 Wrapper。联表、`FOR UPDATE`、特殊审计更新等 SQL 放在 Mapper 注解方法或对应 XML，使用 `#{...}` 绑定参数，禁止拼接用户输入。
- Controller、Service、Guard 不内嵌 SQL。内部批次或取首条的数量限制用 `QueryLimit.rows`，不直接调用 Wrapper 的 `last`、`apply` 或 `setSql`。需要读取软删除记录时，在 Mapper 显式写 SQL 并说明原因，不能以 JDBC 绕过逻辑删除。
- 新增业务表同步提供准确的 `@TableName` 实体和 `BaseMapper`。所有业务物理表（包括已有表）都必须通过 [PhysicalTableEntitySelectIntegrationTest](src/test/java/top/aiolife/database/PhysicalTableEntitySelectIntegrationTest.java) 的真实 PostgreSQL 实体全字段查询。禁止增加 JDBC 表清单或跳表绕过检查。
- 访问方式变更须保留用户归属、逻辑删除、审计字段、锁顺序及事务边界。`FOR UPDATE` 等必须回源的查询禁用查询缓存并刷新一级缓存，如 `@Options(useCache=false, flushCache=Options.FlushCachePolicy.TRUE)`。由 [LockQueryMappingTest](src/test/java/top/aiolife/database/LockQueryMappingTest.java) 验证。
- JDBC 仅可用于测试夹具、结构检查等非生产业务查询。数据源及事务管理配置不属于业务查询。`PersistenceArchitectureTest` 检查生产源码边界，禁止为业务代码增加豁免。

### PostgreSQL 读写语义

- 数字状态列用 `smallint/integer`，Boolean 实体通过 MyBatis 类型处理器绑定 0/1。数字状态 DTO 的 SQL 表达式显式返回 0/1，不直接投影 PostgreSQL boolean。
- JSON 用 `jsonb`，二进制用 `bytea`，本地日期时间用 `timestamp without time zone`。连接保留 `stringtype=unspecified` 以按目标类型绑定 JSON 字符串，`CONCAT` 等变参函数的参数显式 CAST。
- 清空可空字段使用显式 `set(..., null)` 或字段级 `FieldStrategy.ALWAYS`，禁止全局空值覆盖。同一 UPDATE 不得重复赋值同一列。
- 可忽略的唯一键冲突在 Mapper 用 `ON CONFLICT` 处理，不能捕获错误后继续已中止的事务。
- 应用显式更新审计时间，不依赖列 DEFAULT 自动更新。笔记、闪念仅切换隐藏状态时，不改变内容时间。
- 可空字段排序用 `QueryOrder` 明确空值位置，原生 SQL 显式写 `NULLS FIRST/LAST`。分页以唯一 ID 兜底。

## 数据库初始化与增量升级

- [SQL 入口](sql/README.md)中的 `sql/migrations/` 是唯一 Flyway 发现目录。日常结构、种子和数据修正新增唯一且高于当前最新版本的 `V` 迁移，保证已有库可执行，不改写已执行脚本。
- 完整 `B` 基线由用户择时生成，保留已有库仍需的增量。历史清理只适用于当时整理的脚本，合并前环境按[已有库升级与登记](docs/数据库初始化与验证.md#已有库升级与登记)处理。
- 按 [SQL 脚本规范](docs/SQL脚本规范.md)维护命名、版本、中文注释与验证说明，对照[数据库表结构](docs/数据库表结构.md)同步实体和调用方。
- 应用启动不迁移。禁止自动 baseline、清库、重建已有库或跳过失败。

### 隔离验证

验证迁移脚本时，使用 Docker 在隔离 PostgreSQL 中运行以下命令。无需先对目标库执行迁移。

```bash
mvn -f tools/flyway/pom.xml verify
```

`verify` 覆盖空库初始化、重复迁移、增量数据保留、事务失败回滚、结构契约及未知非空库拒绝。还须按[同步与验收](docs/SQL脚本规范.md#7-同步与验收)核对本次增量从声明的变更前结构升级后的结果。空库通过不能替代已有库升级验证，H2 仅限局部单元夹具，不能证明 PostgreSQL 方言正确。

### 目标库迁移

**`flyway:migrate` 会修改 `FLYWAY_URL` 指向的数据库。** 仅在用户已授权数据库变更且已核实目标环境和数据库后执行。未获授权时只交付增量脚本和相关文档，不对目标库执行变更。详见 [SQL 规范](docs/SQL脚本规范.md#6-结构修改增量升级与初始化)。

- 连接信息通过 `FLYWAY_URL`、`FLYWAY_USER`、`FLYWAY_PASSWORD` 注入。先单独运行 `mvn -f tools/flyway/pom.xml compile flyway:info`，核对迁移历史和待执行版本。
- 未知非空库先做[只读结构预检](docs/数据库初始化与验证.md#结构预检与测试)。无 Flyway 历史的非空库须提供匹配 SQL 来源与目标登记版本的 v6 PostgreSQL `schema.contract`，另行核实截至该版本（含）的种子数据和数据修正均已落实。结构或数据不符、无法确认时停止登记。
- 结构和数据均核实后，按授权使用同一契约和版本显式执行 `flyway:baseline`。登记后重新单独运行 `flyway:info`，核对登记版本和剩余待执行版本，再按需迁移。

```bash
# 仅在已获授权、已核实目标库和待执行版本后运行
mvn -f tools/flyway/pom.xml compile flyway:migrate flyway:validate
```

## 开发与验证

下列命令按需在本仓库用 Maven 执行，见 [README](README.md#开发与验证)。专项排查优先指定单方法或单类。分别报告数据库、外部服务、真实设备和部署的实际结果及未验证项。

| 用途 | 命令 |
| --- | --- |
| 启动、跳过测试打包 | `mvn spring-boot:run`、`mvn clean package -DskipTests` |
| 常规测试，排除 `external` 组 | `mvn test` |
| 按需包含外部服务测试 | `mvn test -Pexternal-tests` |
| 单类 | `mvn test -Dtest=TimeTrackerCategoryControllerIntegrationTest` |
| 单方法 | `mvn test -Dtest=TimeTrackerCategoryControllerIntegrationTest#testList_获取分类列表` |
| [SpotBugs 生产字节码检查](README.md#spotbugs-字节码检查) | `mvn compile spotbugs:check`，已有本次编译结果时使用 `mvn spotbugs:check` |

- SpotBugs 高优先级告警应先修复根因。确认为误报时，仅在对应方法上按告警编号精确标记，说明业务依据并保留相应用例，禁止全局屏蔽。
- 测试用中文描述场景，如 `testMethod_测试场景描述()`。优先用 Maven Surefire，保留 `maven-dependency-plugin:properties` 解析的 Mockito JVM 启动代理，不依赖动态挂载或放宽 JVM 限制。
- 需要模拟登录的 Controller 集成测试继承 [BaseIntegrationTest](src/test/java/top/aiolife/record/api/BaseIntegrationTest.java)，复用 Spring Boot 测试、事务、Sa-Token Mock（默认用户 `1L`）和 `assertSuccess`。
- 验证真实认证链路时保留实际路由、认证拦截器和 Sa-Token，不能用上述登录 Mock 代替鉴权。参考 [WechatAuthHttpIntegrationTest](src/test/java/top/aiolife/sso/wechat/WechatAuthHttpIntegrationTest.java)，仅模拟微信、邮件等外部依赖。
- PostgreSQL、Redis 使用隔离测试环境，不能只凭 `test` profile 判断已隔离。临时库启动完整后端联调、E2E 或启动对照时，必须同时指定测试专用 MinIO 端点、桶及凭据。
- 未测定时任务时显式设 `AIO_LIFE_SCHEDULING_ENABLED=false`。
- `PostgresqlRegressionIntegrationTest` 通过 Testcontainers 自建 PostgreSQL 18，不读业务连接，需 Docker。
- `RelationshipElementIdIntegrationTest` 用 Docker 自建隔离 Neo4j 5.26.0，验证创建、详情、更新的关系 ID 原样往返及跨用户更新拒绝，不访问业务图库。可用 `-Daio.life.test.neo4j.image=neo4j:<version>` 指定本地镜像，报告实际验证版本。

## 配置、部署与监控

- 敏感配置通过 `AIO_LIFE_*` 环境变量注入，生产必须覆盖 `AIO_LIFE_JWT_SECRET` 等开发默认密钥。变量与依赖说明见 [README](README.md#3-配置环境)，默认值以 [application.yml](src/main/resources/application.yml) 为准。
- Druid 连接池保留空闲连接检测和失效连接回收。定时调度默认开启，LeetCode 同步 cron 可配置。关系图谱默认关闭，按需设置 `AIO_LIFE_NEO4J_ENABLED=true`。
- 主应用默认端口 `45678`，路径前缀 `/api`。管理端口 `45679` 提供 `/actuator/health`、`/actuator/prometheus` 和 `/actuator/info`。日志通过 `traceId`、`spanId` 关联。
- 镜像构建与发布见 [docker-publish.yml](.github/workflows/docker-publish.yml)，运行见 [Docker 部署](README.md#使用-docker-部署)。单独核实目标环境部署，不能以镜像发布代替。不要依赖已移除的 `deploy.sh` 或历史 SSH 步骤。
