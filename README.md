# AIO Life Server

AIO Life 的业务后端，提供生活记录、目标与待办、财务与物品管理、第三方同步、账号权限和 MCP 工具。Web、移动端和浏览器插件共用此服务；独立只读查询服务另见 [aio-life-query](https://github.com/lys1313013/aio-life-query)。

- [项目总览与跨端文档](https://github.com/lys1313013/aio-life)
- [后端文档目录](docs/README.md) · [开发规范](AGENTS.md)
- [HTTP 接口约定](docs/HTTP接口请求约定.md) · [OpenAPI 调用指南](docs/AI接口调用指南.md) · [MCP 接入](docs/mcp/streamable-http.md)

## 环境与依赖

| 依赖 | 要求与用途 |
| --- | --- |
| Java / Maven | JDK 21；构建镜像使用 Maven 3.9，依赖版本以 [pom.xml](pom.xml) 为准 |
| PostgreSQL | 仅支持 PostgreSQL 18+；迁移及 CI 使用真实 PostgreSQL，具体边界见 [SQL 规范](docs/SQL脚本规范.md) |
| Redis | 登录会话、二级锁解锁状态、缓存、分布式锁和定时任务需要 |
| MinIO | 附件、头像、封面、导出等文件功能需要；不使用文件功能时可暂不配置 |
| SMTP | 邮箱验证码、注册及邮件相关功能需要；默认配置为 QQ 邮箱 SMTP |
| Neo4j | 人际关系图谱需要，默认关闭 |

核心技术为 Spring Boot 4.2.0、MyBatis-Plus、Sa-Token JWT、Redis / Caffeine、MinIO、MapStruct 和 Log4j2；使用 Micrometer + Brave 提供指标与链路日志。详细版本统一查看 `pom.xml`，不在此重复维护完整依赖清单。

## 缓存约定

Spring Cache 默认使用 [Redis](src/main/java/top/aiolife/config/RedisConfig.java)。可变业务数据优先复用已有共享缓存和失效逻辑。进程内只缓存按键确定后不会变化的结果，例如按上海日期区分的 LeetCode 每日一题标识。地图的单实例请求计数与并发许可按[地图限流规则](docs/腾讯地图代理接入.md)管理。

- 用户资料和基本信息共用 `userInfo:v1`，按用户 ID 缓存 1 小时。资料变更时清理该用户的条目。头像地址按当前服务配置生成，鉴权直接读取对应权威数据。
- 时迹推荐复用日列表、分类和工作日历的同类日查询。推荐时段与分类按当前时间计算，见[时迹单日查询](docs/HTTP接口请求约定.md#时迹单日查询2026-10-04)。
- 微信读书经[共享读取缓存](src/main/java/top/aiolife/record/weread/WereadReadCache.java)的请求成功保留 5 分钟，读取异常冷却 30 秒。CSDN 主页解析结果缓存 30 秒，微信扫码入口探测结果缓存 1 分钟。

## 本地启动

### 1. 获取代码

```bash
git clone https://github.com/lys1313013/aio-life-server.git
cd aio-life-server
java -version
mvn -version
```

已有 AIO Life 主仓库时，可使用主仓库的 `scripts/setup-repositories.sh` 初始化 Web、后端和移动端。

### 2. 准备数据库

先准备 PostgreSQL 和 Redis，再按[数据库初始化与验证](docs/数据库初始化与验证.md)创建 `aio_life` 数据库并完成结构和种子初始化。地址变量 `AIO_LIFE_DB_URL` 只填 `host:port`；库名、用户名、密码分别使用 `AIO_LIFE_DB_NAME`、`AIO_LIFE_DB_USERNAME`、`AIO_LIFE_DB_PASSWORD` 配置。

Druid 连接池最多同时使用 20 个连接。获取连接等待上限由 `AIO_LIFE_DB_MAX_WAIT_MS` 配置，默认 5000 毫秒，独立于建连和读写超时。

数据库迁移通过独立 Flyway 工具执行，需要 Maven 和 Java 21。连接通过 `FLYWAY_URL`、`FLYWAY_USER`、`FLYWAY_PASSWORD` 环境变量注入；创建好空库后，在后端仓库执行：

```bash
mvn -f tools/flyway/pom.xml compile flyway:migrate flyway:validate
```

当前执行链仅使用 `sql/migrations/`，结构预检使用 v6 PostgreSQL 契约。旧库结构、数据及历史修正脚本均已清理，原文件通过 Git 历史追溯；数据库初始化与完整性检查见[数据库初始化与验证](docs/数据库初始化与验证.md)。应用启动不会自动迁移数据库。

日常结构和默认数据变更新增不可改写的 `V` 迁移；维护者在选定节点生成新的完整 `B` 基线。新库不再创建固定密码管理员，先通过注册流程建立账号，再由受控管理流程授权。

### 3. 配置环境

Maven、`java -jar` 和 `start.sh` 都不会自动加载 `.env`。启动前在当前终端或进程管理器注入环境变量；下列值须按本机配置填写：

```bash
export AIO_LIFE_DB_URL='127.0.0.1:5432'
export AIO_LIFE_DB_PASSWORD='<应用数据库账号密码>'
export AIO_LIFE_REDIS_HOST='127.0.0.1'
export AIO_LIFE_REDIS_PORT='6379'
export AIO_LIFE_REDIS_PASSWORD=''
export AIO_LIFE_JWT_SECRET='<独立的随机签名密钥>'
export AIO_LIFE_NOTIFICATION_ENCRYPTION_KEY='<至少16位的稳定加密主密钥>'
export AIO_LIFE_SERVER_BASE_URL='http://localhost:45678/api'
```

| 配置 | 使用场景 |
| --- | --- |
| `AIO_LIFE_MINIO_ENDPOINT`、`AIO_LIFE_MINIO_ACCESS_KEY`、`AIO_LIFE_MINIO_SECRET_KEY`、`AIO_LIFE_MINIO_BUCKET_NAME` | 文件存储；默认地址 `http://localhost:1300`，业务桶 `aiolife`，需准备可访问的桶与相应权限 |
| `AIO_LIFE_MAIL_USERNAME`、`AIO_LIFE_MAIL_PASSWORD` | 邮箱账号与 SMTP 授权凭据；其他供应商需同时覆盖 `spring.mail.*` |
| `AIO_LIFE_BANK_CARD_ENCRYPTION_KEY` | 保存或读取卡号需要；值为 **32 字节随机数据的 Base64 编码**，不是任意 32 位文本 |
| `AIO_LIFE_NOTIFICATION_ENCRYPTION_KEY` | 加密通知凭据、[微信读书](docs/update/2026-09-11_weread.md)等第三方账号令牌、微信 AppSecret、地图及其他系统配置密钥；至少 16 位，保存加密数据后应保持稳定 |
| `AIO_LIFE_NEO4J_ENABLED`、`AIO_LIFE_NEO4J_URI`、`AIO_LIFE_NEO4J_USERNAME`、`AIO_LIFE_NEO4J_PASSWORD` | 启用并连接关系图谱；开关默认 `false` |
| `AIO_LIFE_SCHEDULING_ENABLED` | 定时调度总开关，默认 `true`；具体任务在 Web「系统管理 → 定时任务」维护 |
| `AIO_LIFE_OPENAPI_ENABLED` | 控制公开 OpenAPI、渐进文档、HTTP Skill 和四个需认证的通用 MCP 工具，默认 `true` |
| `AIO_LIFE_QUERY_ACCESS_ENABLED`、`AIO_LIFE_QUERY_ACCESS_SERVICE_KEY`、`AIO_LIFE_QUERY_ACCESS_ALLOWED_APPS` | 对接独立 Query 服务；默认关闭，按 [Query README](https://github.com/lys1313013/aio-life-query/blob/main/README.md)配置双方凭据 |

完整配置与默认值见 [application.yml](src/main/resources/application.yml)。真实密码、Token 和密钥不写入仓库。部署时替换开发默认密钥，保存好银行卡及通知加密主密钥；直接更换会使已有密文无法解密。公网 `AIO_LIFE_SERVER_BASE_URL` 必须包含 `/api`，例如 `https://aiolife.top/api`。

### 4. 启动与确认

```bash
mvn spring-boot:run
```

也可使用 `./start.sh`，先检查 PostgreSQL / Redis 和已启用的 Neo4j 端口，再启动应用；它不创建数据库、不执行迁移、不拉起依赖容器。`./start.sh --clean` 会先清理编译产物，`SKIP_DEPS_CHECK=true` 可跳过端口检查。

启用关系图谱的已有库升级前，需执行 [Neo4j 数据迁移](neo4j/migrations/README.md)。

| 入口 | 默认地址 |
| --- | --- |
| 业务 API 前缀 | `http://localhost:45678/api` |
| [AIO Life API Skill](src/main/resources/skills/aio-life-api/SKILL.md) | `http://localhost:45678/api/docs/skills/aio-life-api/SKILL.md` |
| API 模块目录 | `http://localhost:45678/api/docs/catalog` |
| 完整 OpenAPI JSON | `http://localhost:45678/api/v3/api-docs` |
| MCP Streamable HTTP | `http://localhost:45678/api/mcp` |
| 完整健康检查（含已启用的邮件检查） | `http://localhost:45679/actuator/health` |
| Docker 容器检查（排除邮件） | `http://localhost:45679/actuator/health/container` |
| SMTP 连接检查（邮件检查开启时可用） | `http://localhost:45679/actuator/health/smtp` |
| Prometheus 指标 | `http://localhost:45679/actuator/prometheus` |

```bash
curl --fail --silent --show-error http://localhost:45679/actuator/health
curl --fail --silent --show-error http://localhost:45678/api/docs/catalog
```

`/api` 是业务前缀，不是首页。OpenAPI 文档默认匿名可读，仓库未集成 Swagger UI。健康检查成功不代表所有可选服务和业务功能已完成联调。

## 开发与验证

以下命令在本仓库执行：

```bash
./lint.sh                                     # 只检查 Java 格式和编码规则
./lint.sh --fix                               # 格式化源码后检查，剩余违规需手动处理
mvn compile spotbugs:check                    # 先更新主应用字节码，再执行 SpotBugs
mvn -f tools/flyway/pom.xml compile spotbugs:check  # 只扫描迁移工具，不执行迁移
mvn test                                      # 默认排除 external 组
mvn test -Dtest=TimeTrackerCategoryControllerIntegrationTest
./test.sh TimeTrackerCategoryControllerIntegrationTest
mvn test -Pexternal-tests                      # 包含外部服务测试，按需使用
mvn clean package -DskipTests                  # 只打包，不代表测试通过
java -jar target/aio-life-server-1.0.0.jar
```

### Java 代码规范

使用 JDK 21，在后端仓库根目录执行 `./lint.sh`。检查覆盖应用与 `tools/flyway` 的生产、测试 Java 源码，排除 `target` 下的生成文件。主项目 `mvn verify` 也会执行两项检查。日常 `mvn test` 和 `mvn package` 不额外执行 lint。

- [Spotless 配置](pom.xml)使用 Palantir Java Format，删除无用导入，按普通、静态导入分组排序，清理行尾空白并补文件末尾换行。可用 `mvn spotless:apply` 单独格式化，修改后检查 Git 差异。
- [Checkstyle 规则](config/checkstyle/checkstyle.xml)检查普通和静态通配符导入、冗余导入、大括号、空语句、单行多条语句、字符串字面量引用比较和 switch 穿透。还检查未使用的局部变量、空 catch、手写 `equals` 与 `hashCode` 的配对及错误重载。确需忽略预期异常时缩小捕获范围，在块内说明原因。
- [架构测试](src/test/java/top/aiolife/core/CoreDependencyArchitectureTest.java)用 ArchUnit 验证编译后的模块依赖、Controller 身份访问和 MyBatis 原生片段调用。[锁查询测试](src/test/java/top/aiolife/database/LockQueryMappingTest.java)验证 Mapper 注解与 XML 的实际缓存设置及同一事务内再次加锁的查询结果，需隔离 PostgreSQL。两者随测试分片执行。

`./lint.sh` 分别执行两个检查，即使其中一项失败也报告另一项结果，任一失败都返回非零。CI 失败时下载 `java-lint-<SHA>` 产物，查看 `site/spotless.html` 的逐文件差异和 `checkstyle-result.xml` 的违规位置。报告保留 7 天。修正后再次执行 `./lint.sh`。

### SpotBugs 字节码检查

[主应用](pom.xml)和[迁移工具](tools/flyway/pom.xml)在各自的 `verify` 阶段扫描生产字节码，使用 `Max` 分析强度和 `High` 告警阈值，排除测试类。已有当前版本的 `target/classes` 时可直接运行 `mvn spotbugs:check`。修改源码后先编译，避免扫描过期产物。源码检查入口 `./lint.sh` 不触发编译。

CI 的 `spotbugs` 作业只从同一次打包的 `test-classes` 归档中解出 `target/classes`，直接运行插件。Flyway 作业复用自身编译结果。[报告校验脚本](scripts/verify-spotbugs-report.py)逐一比对类名，空扫描、漏扫、缺失依赖和分析错误都会阻断发布。主应用的 `spotbugsXml.xml` 上传至 `spotbugs-<SHA>`，保留 7 天。工具报告随 `flyway-migrations-<SHA>` 上传。

### 自动化验证

Surefire 默认使用 `test` 配置，部分集成测试仍需要已初始化的 PostgreSQL / Redis；应指向隔离测试环境，不能因为启用 `test` profile 就认为数据访问已隔离。配置见 [application-test.yml](src/test/resources/application-test.yml)，CI 环境见 [docker-publish.yml](.github/workflows/docker-publish.yml)。数据库验证与增量测试另见[数据库初始化与验证](docs/数据库初始化与验证.md)，初始化检查通过不能替代已有库升级验证。

CI 通过 Maven 统一打包。主代码与测试代码的编译输出分开缓存，主缓存键包含 JDK、Maven、构建选项、POM 和 `src/main` 的 Git 树，测试缓存键还包含 `src/test`。只精确复用匹配的类和资源。每次重新生成 JAR、切分测试并执行所有分片。更改缓存格式或未列入指纹的编译参数时，同步更新工作流内的缓存版本。

[分片脚本](scripts/ci-test-shards.py)按顶层类分配普通测试，新包默认进入 `platform`。共享 `AttachmentDatabaseFixture` 的测试放在同一分片，使用相同 [Spring 测试配置](src/test/java/top/aiolife/record/api/RecordApplicationTest.java)的用例尽量复用同一应用上下文。各作业与编译并行准备环境，下载产物前由[等待脚本](scripts/wait-ci-package.sh)核对本次运行中对应的上传步骤。普通分片使用独立的 PostgreSQL 18、Redis 和 Flyway 初始化流程，直接运行 Maven 的 `dependency:properties` 和 `surefire:test`，保留 Mockito 启动代理。

普通分片排除 `integration` 与 `external`，Testcontainers 按关系图谱和其余模块分开执行 `integration`，仍排除 `external`。使用 [PostgresFixture](src/test/java/top/aiolife/support/PostgresFixture.java) 的测试在同一 JVM 内复用 PostgreSQL 18 容器，每个测试类从已初始化的模板独立建库，容器随测试进程回收。`PostgresqlRegressionIntegrationTest` 和 Flyway 迁移验证仍各自使用隔离容器。测试和迁移验证步骤通过 `JAVA_TOOL_OPTIONS` 为子 JVM 设置 `-XX:TieredStopAtLevel=1`，不改变运行镜像的 JVM 配置。

非 PR 构建在编译期间预热探针的固定镜像层。JAR 就绪后，单平台 OCI 镜像构建与分层验证并行运行。构建任务把[应用层与其余层分开归档](scripts/split-oci-layers.py)。`runtime-image` 含完整清单、配置和应用层，`runtime-layers` 含其余压缩层。两者合并才是可离线使用的完整 OCI 目录，均保留一天。

独立的 `lint` 作业与编译并行执行 `./lint.sh`，不改写源码。只有 lint、SpotBugs、全部测试分片、迁移验证与镜像探针通过后，发布任务才下载 `runtime-image`、校验镜像架构和提交 SHA。Skopeo 在推送时使用仅限本步骤的临时认证文件向 ACR 鉴权，按摘要复用已有层。仓库缺层时从本次运行下载 `runtime-layers` 补齐，不重建镜像。先按 Docker schema 2 格式推送完整 SHA，再并行推送其他标签并核对摘要。PR 不构建或推送镜像。

纯文档修改检查差异和链接，无需运行业务测试或构建。业务改动按影响范围验证；数据库、外部服务、真实设备及部署结果分别报告。

请求 DTO 变更后，从 AIO Life **主仓库**执行：

```bash
python3 scripts/generate-api-contracts.py
python3 scripts/generate-api-contracts.py --check
```

提交前阅读 [AGENTS.md](AGENTS.md)。跨仓库推送使用主仓库的 `python3 scripts/push-repositories.py`，前提与失败恢复见[统一推送说明](https://github.com/lys1313013/aio-life/blob/main/docs/API参数规范.md#本地统一推送与联合检查)。

## 接口约定

- 业务请求使用 `Authorization: Bearer <token>`；支持 API Key 的入口同样使用该请求头，具体权限以接口定义为准。
- 普通 JSON 响应为 `{ "code": 0, "message": null, "data": ... }`，只有整数 `code == 0` 表示业务成功。文件、流式响应和 MCP 按各自协议处理。
- ID 在客户端全程保留字符串；`Long/long` 默认输出字符串，分页 `total` 有字段级数字序列化，不凭字段名推断类型。
- 分页使用 `page/pageSize`，从第 1 页开始；日期、可空字段、数值范围及枚举按当前 DTO / OpenAPI 声明。
- 查接口先读 `/docs/catalog`，再用 `/docs/operations` 搜索并获取单接口详情；MCP 使用 `tools/list` 发现当前工具和 `inputSchema`，通过 [Skills、资源或只读工具](docs/mcp/streamable-http.md#技能发现与读取) 获取调用指南。专用工具未覆盖时，可用 [四个通用 MCP 工具](docs/mcp/streamable-http.md#渐进式调用-rest) 在连接内搜索操作、读取单个契约并执行。

完整约定见 [HTTP 接口请求约定](docs/HTTP接口请求约定.md)与 [AI 接口调用指南](docs/AI接口调用指南.md)。

## 使用 Docker 部署

从 Sa-Token 1.40 升级到 1.46 时，应同时切换所有后端实例。新版 Redis 会话使用 `aio:sa:v2:` 前缀，用户需重新登录一次。旧会话无法由新版本反序列化，保留到自然过期即可，无需清空 Redis。请勿同时对外运行两个版本，否则各版本的会话撤销不能互相生效。

先在容器可达的 PostgreSQL / Redis 中准备业务账号和当前数据库结构。`.env` 使用不含 `export` 的 `KEY=value` 格式；容器内 `localhost` 指自身，依赖地址须对应实际容器网络或宿主机入口。

```bash
docker build -t aio-life-server:latest .
docker run -d --name aio-life-server \
  -p 45678:45678 \
  --env-file .env \
  aio-life-server:latest
```

[Dockerfile](Dockerfile)分阶段构建并以非 root 用户运行，构建阶段使用 BuildKit 缓存 Maven 依赖，仅编译生产源码。`JAVA_OPTS` 可覆盖 JVM 参数。示例只发布业务端口；管理端口 45679 按监控网络需要单独开放。

两种镜像的 Docker 探针均访问 `/actuator/health/container`，保留数据库、Redis 和其他已启用的检查，仅跳过 SMTP 连接。监控邮件可用性时使用 `/actuator/health/smtp`，它会测试连接，不发送邮件。邮件故障仍会影响 `/actuator/health` 的整体状态。

两种 Docker 构建均先复制固定 SkyWalking Agent，再按 Spring Boot `dependencies`、`spring-boot-loader`、`snapshot-dependencies`、`application` 分层复制。最终 `/app/app.jar` 是引用外部依赖的精简启动 JAR，不再包含全部依赖；启动命令仍为 `java $JAVA_OPTS -jar app.jar`。解包文件的时间戳归一化，避免同一依赖因重新打包时间不同生成新层。普通业务代码更新只改变应用层；依赖、Agent 或基础镜像升级时，对应层仍需重新下载。首次切换分层布局需要下载新层，后续更新才能复用。

CI 在运行机上用 JDK 21 解包与测试分片同一次编译生成的 JAR，把分层目录作为 Docker 构建上下文。发布前 CI 用同一业务 JAR 生成两个仅探针 class 字节码及 ZIP 时间不同的版本，强制重新解包并对比 OCI 压缩层摘要：只允许 `application` 层变化；直接加载对比后的 B 归档，通过镜像原始入口验证依赖类加载、非 root 用户、`JAVA_OPTS` 以及启用／未启用 Agent 的启动。不连接业务数据库或 OAP。本地复现需要 Docker Buildx、Python 3.11+ 与 JDK 21：

```bash
python3 scripts/verify-image-layers.py --jar target/aio-life-server-1.0.0.jar
```

结果及 OCI 镜像位于 `target/image-layer-check/`，CI 上传其中的 `report.json`；探针镜像运行后自动删除。此检查验证镜像分层和启动入口，不代替业务集成或部署验收。

### SkyWalking Java Agent

[Dockerfile](Dockerfile)（源码构建）和 [Dockerfile.runtime](Dockerfile.runtime)（CI 统一编译的 JAR）均从固定版本及镜像摘要的 `apache/skywalking-java-agent:9.8.0-alpine` 构建 Agent 层。两条路径共用 [插件裁剪脚本](scripts/prune-skywalking-plugins.sh)，在复制到 `/opt/skywalking-agent` 之前移除后端用不到的插件，保留现有链路使用的插件、激活组件和 Agent 配置。部署沿用原有环境变量。最终镜像继续使用原 Java 21 基础镜像、非 root 用户和 JVM 内存参数；Agent 默认不加载。

在以下两个时机复核插件裁剪清单。

- **新增中间件依赖**时，确认新依赖的链路追踪需要哪些插件。如果所需插件在裁剪清单中，将对应 JAR 从清单移除。
- **升级 SkyWalking** 时，同步更新两份 Dockerfile 中的 Agent 版本和镜像摘要。按新版 Agent 的 `skywalking-plugin.def` 核对插件与 JAR 的对应关系，处理改名、拆包或合包，并保留现有链路所需的插件。

使用主仓库 Compose 时已经自动启用 Agent；下面的变量用于手动 `docker run`，已有 `JAVA_TOOL_OPTIONS` 时追加 Agent 参数。使用 Compose 时无需在 `.env` 重复填写 `-javaagent`：

```dotenv
JAVA_TOOL_OPTIONS=-javaagent:/opt/skywalking-agent/skywalking-agent.jar
SW_AGENT_NAME=aio-life-server
SW_AGENT_COLLECTOR_BACKEND_SERVICES=skywalking-oap:11800
SW_AGENT_SAMPLE=-1
SW_LOGGING_OUTPUT=CONSOLE
```

`SW_AGENT_SAMPLE=-1` 表示不限制采样数量，需配合 OAP 的 100% 采样策略；数据保留期在存储端配置。Agent 日志默认输出控制台，可通过 `docker logs` 查看。容器须能解析并连接 OAP 地址，容器内 `127.0.0.1` 指向自身。主仓库的 [docker-compose.yml](https://github.com/lys1313013/aio-life/blob/main/docker-compose.yml) 已合并 Agent 启用参数，并将后端同时接入业务网络和已有的 SkyWalking 网络，不需要额外 Compose 文件或宿主机 Agent 目录挂载。先启动 SkyWalking，再使用主仓库的 `docker compose up -d`；默认外部网络为 `skywalking_default`，可通过 `.env` 的 `SKYWALKING_NETWORK` 覆盖。

发布新镜像后重建后端容器才会生效。验收时先检查 Agent 加载及连接日志，再请求一个只读业务接口，确认 SkyWalking 中出现服务、接口链路和 JVM 指标，并检查业务接口响应。基础镜像验证应分别运行未启用和启用 Agent 的 Java 冒烟程序，检查非 root 身份、JVM 参数及 Agent 加载日志；业务链路另行验证。

现有日志 `traceId` / `spanId` 仍来自 Micrometer/Brave，与 SkyWalking Trace ID 不同。本改动仅提供 Agent 接入能力；日志关联需另外集成 Log4j2 Toolkit 并输出完整 SkyWalking Trace ID，不修改现有日志与追踪行为。官方参考：[容器接入](https://skywalking.apache.org/docs/skywalking-java/latest/en/setup/service-agent/java-agent/containerization/)、[Agent 配置](https://skywalking.apache.org/docs/skywalking-java/latest/en/setup/service-agent/java-agent/configurations/)。

### 其他容器编排

仓库中的 Compose 文件各自独立，不是一键启动整套业务的入口：

| 文件 | 内容与前提 |
| --- | --- |
| [docker/docker-compose.yml](docker/docker-compose.yml) | Prometheus / Grafana，不提供 PostgreSQL、Redis 或业务应用 |
| [docker/docker-compose-minio.yml](docker/docker-compose-minio.yml) | MinIO；须先准备 `docker/.env` 中的 `MINIO_PORT`、`MINIO_CONSOLE_PORT`、`MINIO_USER`、`MINIO_PASSWORD`，从根目录运行时同时传 `--env-file docker/.env` |
| [docker/docker-compose-neo4j.yml](docker/docker-compose-neo4j.yml) | Neo4j；应用需另行开启图谱并匹配连接凭据 |

Compose 示例中的默认账号和密码仅供本地使用。镜像发布流程见 [GitHub Actions](.github/workflows/docker-publish.yml)；镜像推送不代表目标环境已部署。仓库没有 `deploy.sh`。

## 功能配置与运维入口

### 认证限流与可信代理

- 默认使用 TCP 对端地址。经反向代理部署时，将后端端口限制在代理可访问的网络内。公网入口覆盖客户端提供的 `X-Forwarded-For` 与 `X-Forwarded-Proto`，可信内层代理再追加自己看到的上一跳地址。
- 在后端环境中设置 `AIO_LIFE_FORWARD_HEADERS_STRATEGY=NATIVE`，并将 `AIO_LIFE_TRUSTED_PROXY_REGEX` 配置为实际代理地址的精确正则。例如实际代理为 `172.22.0.7` 时填 `172[.]22[.]0[.]7`，多地址用 `|` 分隔。默认正则匹配不到任何地址。部署后通过直连和代理路径分别检查认证日志记录的 IP。
- 登录限额可通过 `aio.life.server.auth.login` 调整。默认单 IP 每 60 秒 60 个请求，单账号每 900 秒 20 次失败，同账号同 IP 每 600 秒 5 次失败。密码校验中的请求暂占失败额度。
- 注册、找回登录密码和找回二级密码共享邮箱冷却及每日发送配额，配置在 `aio.life.server.auth.code`。日界线默认按 `Asia/Shanghai`，可用 `AIO_LIFE_AUTH_CODE_ZONE` 覆盖。额度按获准发送的请求计入，邮件服务器异常后仍需等冷却。到达限额返回 `429`，`Retry-After` 单位为秒。
- 升级时将所有认证流量切换到新版本实例。升级前发出的验证码需要重新获取。

### 首页插画

[HomeSceneController](src/main/java/top/aiolife/record/api/HomeSceneController.java) 按 `GET /api/assets/home-scenes/{version}/{theme}/{period}.webp` 匿名读取 [JAR 内置的 WebP](src/main/resources/home-scenes/)。每版包含四季和 20 个节日各 8 个时段，共 192 张。`v3` 为浅色版，`v4` 为独立绘制的深色版，均为 1040 × 440 的左侧主体插画，含窄屏取景所需的顶部天空。移动端根据应用外观选择版本。`v1`、`v2` 保留原图和缓存地址。无需数据库、MinIO 或 Redis。仅允许匹配路径的插画，账号、昵称和日期不进入 URL 或图片。

外部统一用 `/assets/home-scenes/`，由网关补上 Java 的 `/api` 前缀。成功响应可公开缓存一年，支持 HEAD 和 If-None-Match。资源不存在时返回 404 和 `no-store`。同一个版本的图片不可覆盖，更新时发布新目录并保留旧目录。部署与验证见[主仓说明](../README.md#首页插画与-esa-缓存)。

### 文件、头像与对象存储

- 附件内部主键与导入结果引用保持 bigint。业务接口中的附件标识（含上传 [`AttachmentVO.id`](src/main/java/top/aiolife/record/pojo/vo/AttachmentVO.java)、`avatarFileId`、`fileId`、`coverFileId`、`fileIds`）统一使用 `attachment.file_key` 的 UUIDv4，由应用以 Java `UUID.randomUUID()` 生成。新库在当前建表脚本中直接创建该列，旧库按其历史迁移回填。[附件升级说明](docs/数据库初始化与验证.md#附件四表升级)
- 头像保存为 `attachment.biz_type='avatar'`、`attachment.biz_id=用户ID` 的单条关联，资料更新不传 `avatarFileId` 保持、`null` 解除关联。公开图片路径为 `/f/{content_hash}.{ext}`；私有附件通过 `/file/preview/{fileKey}`、`/file/download/{fileKey}` 登录并校验归属及业务权限，MinIO 桶保持私有。
- 阅读、观影远程封面只允许配置白名单域名的 HTTPS 地址，不跟随重定向。`AIO_LIFE_DOUBAN_COVER_ALLOWED_DOMAINS` 默认 `doubanio.com`，信任其全部子域名；显式空值禁用远程下载。其他来源使用上传得到的 `fileId`。相关安全修复记录见[文件内容安全](docs/file-content-security.md)，接口行为以当前实现为准。
- Web「系统管理 → 对象存储」仅管理员可用，按前缀和游标浏览当前业务桶，支持预览、下载及删除无业务引用的单个对象。[删除保护](src/main/java/top/aiolife/system/service/StorageFileReferenceGuard.java)会拒绝删除已登记的 `storage_object`，并核对 `attachment` 引用（含未绑定和逻辑删除记录）。不提供上传、批量目录删除或桶策略修改。MinIO 凭据需具备 `ListBucket` / `GetObject` / `DeleteObject` 权限；入口种子为 `sql/migrations/V20261110_02_006__menus.sql`。

### 登录、隐私与通知

- 微信登录在「系统配置 → 微信小程序与订阅通知」维护 AppID / AppSecret；客户端不得保存 AppSecret。接入与发布顺序见[微信小程序登录](docs/微信小程序登录.md)。
- 微信订阅通知默认关闭，模板需匹配实际字段，配置及验收见[订阅消息接入](https://github.com/lys1313013/aio-life/blob/main/docs/微信小程序订阅消息接入.md)。
- 正式使用注册与账号注销前，填写真实运营主体和可收信邮箱；协议版本、注销清理与联调要求见[隐私政策与账号注销](docs/隐私政策与账号注销.md)。
- 验证码频率限制统一读取 `aio.life.server.auth.code.*`，由启动配置维护，不属于后台动态配置。

### 已登录 App 扫码登录 Web

Web 入口为 `/auth/app-qrcode-login`，已登录的 App / 微信小程序通过「我 → 扫码登录」扫描并核对四位数字后确认。此功能使用自有账号会话，与微信小程序码登录分别配置，不要求微信开放平台配置。

接口前缀 `/api/auth/qr-login`，只允许登录会话授权，API Key 不可代替用户确认。二维码有效期 120 秒；浏览器查询凭据使用 `X-QR-Secret` 请求头，兑换和撤销凭据使用请求体，不放入 URL 或持久化存储。完整请求字段查询 OpenAPI。

正式环境使用 HTTPS。发布顺序为后端、Web、移动端，Redis 须可用；反向代理保留 `Authorization` / `X-QR-Secret` 并禁用本组接口缓存。App 需重新打包扫码原生模块，H5 不提供摄像头扫码入口。专项测试为 `QrLoginHttpIntegrationTest`，真实设备验收需单独执行。

### 生活足迹

入口 `/record/life-footprints`，接口前缀 `/api/life-footprints`。起止日期使用 `yyyy-MM-dd`，结束日期必填，`9999-12-31` 表示至今；不使用 `ongoing`。暂不使用乐观锁，同账号多端编辑以最后成功保存为准；请求结果不确定时先重新读取确认。

Web 和[移动端 H5](../aio-life-mobile/src/pages/life-footprints/tencent-map.ts)使用腾讯 GL 同源代理，微信和 App 使用原生地图。各端统一使用 GCJ02。iOS 未配置原生地图 Key 时可使用时间线、统计和外部地图核对。管理员维护 `footprints.tencent` 的展示 Key、搜索解析 Key，以及 `footprints.baidu` 的查询 AK。这些服务端凭据加密存入 `sys_config`，不下发给客户端。搜索采用百度优先，配额耗尽或并发受限时切换腾讯；不根据免费余额判断切换。

两个腾讯 Key 必须不同，搜索解析凭据需按服务商要求配置出口 IP 权限。GL 代理依赖本站登录和限定路径 Cookie；默认 `style1` 需在腾讯控制台绑定白浅模板。具体路由、权限、配额回退与配置语义见[腾讯地图代理接入](docs/腾讯地图代理接入.md)。模拟测试不代表真实地图权限、额度或定位精度验收。

省市区县乡镇目录由 `sys_region` 提供，接口为 `/system/regions` 与 `/system/regions/{code}/path`，需登录但不需要地图 Key。当前为固定 2023 快照，不涵盖港澳台及海外；手填地址与选点仍可使用。来源、许可及更新方式见[地区数据](docs/data/china-regions.md)。

### MBTI 接口配置

「系统管理 → 系统配置」维护 `mbti.api`，保存后即时生效。首次保存前读取 `AIO_LIFE_MBTI_*` 初始值，此后以数据库为准；清除密钥不会重新回退环境变量，MBTI 缺少密钥时提示管理员配置。

密钥留空保留、填写替换、显式清除；接口只返回是否已配置。修改 MBTI 服务地址时须重新填写密钥或明确清除，避免向新地址发送原密钥。加密依赖稳定的 `AIO_LIFE_NOTIFICATION_ENCRYPTION_KEY`。

## 代码与文档结构

```text
src/main/java/top/aiolife/
├── sso/            # 登录、用户、API Key、文件与二级锁
├── record/         # 时迹、目标、待办、阅读、财务、同步等生活记录
├── system/         # 菜单、字典、系统配置、日志与对象存储管理
├── bankcard/       # 银行卡与卡面
├── capture/        # 浏览器采集
├── export/         # 个人数据导出
├── scheduling/     # 定时任务编排
├── wardrobe/       # 衣柜
├── membership/     # 会员平台与订阅
├── feedback/       # 用户反馈
├── relationship/   # 可选关系图谱
├── mcp/            # MCP 工具注册与认证
├── docs/           # OpenAPI 渐进查询
├── core/           # 公共组件
└── config/         # 全局配置
sql/                # 全量基线、增量、业务与菜单种子
scripts/            # 数据库验证与参考数据生成
docker/             # 可选基础设施 Compose 与监控配置
docs/               # 当前契约、接入说明与历史记录
```

业务模块按 API、Service、Mapper、POJO 分层；PostgreSQL 业务访问统一使用 MyBatis-Plus / MyBatis Mapper。完整架构边界与测试要求见 [AGENTS.md](AGENTS.md)，专题入口见[后端文档目录](docs/README.md)。

## 授权

本仓库未附独立 `LICENSE` 文件，项目授权需向维护者确认；第三方代码、图标与其他资源遵循各自许可证。
