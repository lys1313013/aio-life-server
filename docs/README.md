# 后端文档目录

启动与常用配置见[仓库 README](../README.md)，开发边界见[AGENTS.md](../AGENTS.md)。接口以当前 Controller、DTO 和 OpenAPI 为准；数据库结构由当前建表脚本与适用增量定义，Flyway 管理执行顺序；唯一操作入口见[数据库初始化与验证](数据库初始化与验证.md)。

| 主题 | 文档 |
| --- | --- |
| 数据库初始化与验证 | [SQL 规范](SQL脚本规范.md)、[数据库初始化与验证](数据库初始化与验证.md)、[表结构](数据库表结构.md) |
| 数据库设计与字段治理 | [数据库字段规范与待确认事项](数据库设计审查与字段规范.md) |
| API 查询与动作 | [HTTP 约定](HTTP接口请求约定.md)、[AI 调用指南](AI接口调用指南.md)、[MCP Streamable HTTP](mcp/streamable-http.md) |
| 鉴权与菜单 | [微信登录与扫码](微信小程序登录.md)、[已登录 App 扫码登录 Web](../README.md#已登录-app-扫码登录-web)、[个人菜单显示](个人菜单显示设置.md) |
| 权限回归 | [写入与副作用](../src/test/java/top/aiolife/security/PermissionMutationTest.java)、[分类归属](../src/test/java/top/aiolife/security/CategoryOwnershipTest.java)、[二级锁边界](../src/test/java/top/aiolife/security/SecondaryLockBoundaryTest.java) |
| 隐私与账号注销 | [协议、联系信息、清理与发布准备](隐私政策与账号注销.md) |
| 个人数据导出 | [部署与维护](个人数据导出.md) |
| 文件与采集 | [附件与来源表设计](附件与来源表设计.md)、[文件内容安全](file-content-security.md)、[浏览器采集](浏览器采集接口.md) |
| 生活足迹 | [腾讯地图代理](腾讯地图代理接入.md)、[地区数据来源](data/china-regions.md)、[业务说明](../README.md#生活足迹) |
| 调度、日志与通知 | [定时任务管理](定时任务管理.md)、[操作和访问日志](操作和访问日志.md)、[Redisson 通知互斥](Redisson通知互斥.md) |
| 业务接入 | [微信读书](update/2026-09-11_weread.md)；数据库执行只维护上方统一入口 |
| 历史评估 | [2026-08-26 架构评估](https://github.com/lys1313013/aio-life-server/blob/e550bc58b5b9b3ce06875c496aa16bfd552b2cd5/docs/架构优化方案.md)、[2026-11-25 Spring Boot 启动对照](update/spring-boot-4.2-startup-2026-11-25.md) |

[2026 年 4 月变更记录](https://github.com/lys1313013/aio-life-server/tree/9c3ec1d0c78e4e2f36dba2c4ca0b0beaa0d70041/update)保留在 Git 历史中。LLM 会话、消息和模型密钥 API 已移除。当前跨端需求见[主仓库文档目录](../../docs/README.md)，历史评审见[待办](../../docs/reviews/README.md)与[回归用例](../../docs/reviews/regression.md)；独立克隆时查看[在线目录](https://github.com/lys1313013/aio-life/blob/main/docs/README.md)。

历史验证保留日期与环境。`target/`、`artifacts/` 中的输出为本机生成物，可能已清理，不代表本次重跑；数据库版本与生产发布均须在目标环境单独核验。
