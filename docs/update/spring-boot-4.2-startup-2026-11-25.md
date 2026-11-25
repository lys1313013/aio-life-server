# AIO Life 后端启动对照（2026-11-25）

基线为后端提交 `9c766e4`（Spring Boot 3.5.16）。候选为同一份业务源码适配 Spring Boot 4.2.0。保留 Java 21、既有 Jackson 2 序列化契约和 Sa-Token 1.40.0，调整 MyBatis-Plus、Druid、springdoc 及 Boot 的模块依赖。数据反映两个可运行应用的整体差异，无法单独估算某个加载器优化的贡献。

## 测量方法

- 使用隔离的 PostgreSQL 18、Redis 7 和 MinIO。先用仓库 Flyway 工具迁移并校验空库，关闭后台调度，再启动应用。两组复用同一套依赖服务。
- 在本机 Docker Desktop 的原生 `linux/arm64` 上构建镜像。两个版本均使用仓库 `Dockerfile.runtime`、Amazon Corretto 21.0.13、2 CPU、1 GiB 容器内存和默认 JVM 参数 `-Xms256m -Xmx512m -XX:+UseG1GC`。SkyWalking Agent 采用镜像默认设置，未加载。
- 每版测两种布局。第一种使用现有镜像中已解包的应用和外置依赖。第二种在同一镜像内将入口 JAR 替换为该版本 Maven 构建的完整可执行 JAR，让类加载器读取嵌套依赖。两种布局均通过镜像原有入口启动。
- 每种组合先试运行，再按 ABBA 次序交替采样，每版每种布局正式计时 6 次，每次创建新容器。计时从调用 `docker start` 前到管理端口的 `/actuator/health/readiness` 首次返回 HTTP 200 且状态为 `UP`。随后检查业务端口 `/api/docs/catalog` 返回 `code: 0` 和非空模块列表。
- 测量包含 Docker 启动、JVM 和应用初始化，依赖服务与宿主机文件缓存保持热态。未计入构建、镜像拉取或首次业务请求耗时。部署目标 `linux/amd64` 需独立测量。

## 容器就绪耗时

| 布局 | Spring Boot | 6 次采样（秒） | 中位数（秒） |
| --- | --- | --- | ---: |
| 当前分层镜像 | 3.5.16 | 5.484、5.227、5.282、5.229、5.325、5.302 | 5.292 |
| 当前分层镜像 | 4.2.0 | 5.224、5.218、5.347、5.442、5.560、5.240 | 5.294 |
| 完整可执行 JAR | 3.5.16 | 6.472、6.256、6.310、6.497、6.519、6.437 | 6.455 |
| 完整可执行 JAR | 4.2.0 | 5.790、5.501、5.483、5.747、5.686、5.563 | 5.625 |

当前镜像两版的中位数差约 2 毫秒，小于探针采样间隔与各组波动。完整 JAR 在本机快约 0.83 秒（12.9%）。所有 24 个正式样本均通过就绪和业务文档检查。

Spring Boot 4.2 的发行说明指出，可执行 JAR 查找类和资源时可以直接读取嵌套依赖。本项目当前的分层镜像已经解包依赖。此次验证未测量 Buildpacks 的构建缓存。[Spring Boot 4.2 发行说明](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.2-Release-Notes#startup-performance-improvements)

## 定向回归

同一组 7 个测试类共 41 项，覆盖 JSON 和分页序列化、Redis 配置、代理、腾讯地图客户端、OpenAPI 及 MCP。基线 41 项全部通过，候选 35 项通过，6 项 MCP 端到端用例在协议初始化阶段报错。

现有 `mcp-spring-webmvc:0.14.0` 的 `WebMvcStreamableServerTransportProvider.handleGet` 调用了 Spring 7 已移除的 `HttpHeaders.containsKey(Object)`，触发 `NoSuchMethodError`，MCP 客户端收到 HTTP 500。该分支用于启动验证。完整回归、生产架构性能与 MCP 迁移仍需单独验证。

## 正式升级分支

`codex/spring-boot-4.2-upgrade` 基于同一个 `main` 提交复用以上适配，并用 MCP Java SDK 2.2.0 与 Spring AI 2.1.0 的 Web MVC 传输模块修复 Spring 7 兼容问题。`/api/mcp` 继续使用 Streamable HTTP，工具参数校验、用户身份和二级锁仍由应用维护。[MCP Spring 传输模块迁移说明](https://docs.spring.io/spring-ai/reference/api/mcp/mcp-overview.html)

HTTP 和 Redis 继续使用项目当前的 Jackson 2 数据契约。Redis 缓存使用同步写入，保证事务提交后的失效和损坏数据回源后的重建立即可见。管理端点使用 Spring Boot 4 的 `access` 配置。

`mvn package` 共记录 1,516 项，1,512 项通过，4 项因依赖专用环境跳过。随后在隔离 MinIO 中补测了导出存储用例。目标 GraphQL 和 Query/Hasura 的 3 项独立网关联调未执行。Flyway 工具的 27 项验证全部通过。

`Dockerfile.runtime` 生成的 `linux/amd64` 镜像在 ARM64 Docker Desktop 上完成模拟运行。就绪探针、业务文档、Info 和 Prometheus 正常。使用隔离数据库中的测试 API Key 完成 MCP `2025-03-26` 协议初始化，列出了 16 个工具并成功调用 `time_tracker_category_list`。这次验证只检查功能与启动，未在真实 amd64 主机上计时。

## 业务接口复核

从 3.5.16 和 4.2.0 实际运行进程分别获取 OpenAPI。默认配置下的 340 条路径、421 个操作一致。新版 springdoc 暴露的 `JsonNode` 内部属性已从文档中移除。复测的 522 个 Schema 中，4 个请求 DTO 补充了已有校验对应的 `minimum: 0`，涉及运动次数和定时任务版本号。

用相同测试账号、数据和 API Key 对照 9 个 HTTP 请求，验证认证、菜单、目标与待办分页、时迹分类及查询、无效日期和文档发现。HTTP 状态码与 JSON 一致，时迹样本的大整数 ID 仍为字符串。新增用例覆盖动态 JSON 文档，20 项 OpenAPI 测试全部通过。
