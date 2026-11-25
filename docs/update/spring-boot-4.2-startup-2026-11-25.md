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
