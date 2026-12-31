# MCP Streamable HTTP 接入说明

## 端点信息

- MCP 端点：`/api/mcp`
- 传输协议：`streamable-http`
- 认证方式：复用现有接口认证
  - `Authorization: Bearer <token>`
  - 或 `Authorization: Bearer <api-key>`

## 技能发现与读取

只需配置现有的 Streamable HTTP 地址和凭据。连接器可选择 API Key，发送方式为 `Authorization: Bearer`。若客户端自动加上前缀，只填写密钥本身。每个用户使用自己的凭据。

| 客户端能力 | 获取 `aio-life-api` 的方式 |
| --- | --- |
| [Skills over MCP](https://modelcontextprotocol.io/extensions/skills/overview) | `server/discover` 声明 `resources` 和 `io.modelcontextprotocol/skills`，由 `skills/list` 发现，按需用 `skills/get` 刷新清单、`resources/read` 读取正文 |
| 支持 MCP 资源 | 从 `resources/list` 找到 `skill://aio-life-api/SKILL.md`，调用 `resources/read` |
| 仅支持工具 | 从 `tools/list` 找到只读工具 `aio_life_skill`，用 `tools/call` 传空对象 `{}` 作为 `arguments`，读取 `content[0].text` |

新版和旧版的 `instructions` 都包含读取提示。是否自动选择、请求批准或加载技能取决于客户端。优先使用已连接的业务工具，MCP 凭据留在连接器中。使用 REST 需要单独的 HTTP 能力和授权。

[SKILL.md](../../src/main/resources/skills/aio-life-api/SKILL.md) 随应用打包。启动时从原始 UTF-8 字节读取 YAML 元数据，生成文件大小和 SHA-256 摘要。清单和原文的私有缓存有效期为 5 分钟。更新后重新发布后端，客户端可重连刷新。匿名 [HTTP 入口](../AI接口调用指南.md#获取-aio-life-api-skill) 受 OpenAPI 开关控制，MCP 读取始终要求认证。

在支持该扩展的 Claude Code 中，若连接名为 `aio-life`，重连后在 `/mcp` 查看协议版本和 View skills，在 `/skills` 查找 `aio-life:aio-life-api`，可用 `/aio-life:aio-life-api` 手动加载。版本、账号和组织设置限制见 [Claude 接入说明](https://claude.com/docs/connectors/building/skills)。

## 工具目录与结果

业务工具共 19 个，覆盖时迹、待办、闪念、首页卡片、阅读、观影、目标、纪念日、B 站及豆瓣想读／想看。另提供 1 个只读指南工具和 4 个通用工具。默认共 24 个。完整清单和现存契约差异见[接口范围](../../../docs/需求/MCP接口需求方案.md)。实际部署版本通过 `tools/list` 发现并读取 `inputSchema`，不把下方的想法示例视为唯一工具。

每次请求携带 Bearer 凭据，有 MCP 会话 ID 时一并发送。调用受二级锁保护的工具时，服务端按当前登录凭据对应的会话检查解锁，API Key 无法获得菜单解锁授权。客户端通过 `tools/call` 返回的 `isError` 和 `content` 检查业务结果。

可选参数没有显式默认值时保持省略，不将枚举第一项当作默认值。分页使用 `page/pageSize`；所有 ID 入参为字符串。`task_project_list` 和 `task_list` 按 `items/total` 翻页，默认第 1 页每页 10 条，上限 100 条。`task_save` 必填 `title`，省略 `projectId` 创建独立任务。调用 `task_update` 时传入任务字符串 `id`、数字 `version`，并至少提供 `title`、`status`、`priority`、`isStarred` 中的一项。两个写入工具都返回最新任务。新增时迹补记历史日期时需同时提供起止分钟。修改时迹时先通过 `time_record_queryByDateRange` 获取 ID，再调用 `time_record_update` 并提供要修改的字段。详细业务规则以工具说明和 `inputSchema` 为准。

首页概览查询使用 `dashboard_cards`。生成未完成提醒时仅采用 `dashboard_pending_reminders` 返回的标题，空数组时不发送提醒。两个工具都只读且无参数，详见[首页卡片提醒](../../../docs/首页功能说明.md#首页卡片提醒)。通用 `api_query` 调用 `/dashboard/tasks` 时同样只列出首页已开启且可见的卡片，调用 `/dashboard/card/{type}` 时拒绝不可见卡片。查看全部展示开关仍使用 `/home/cards`。

## 渐进式调用 REST

无需为每个 Controller 方法注册工具。新旧协议及 REST 调试入口共用同一工具注册表。开启 `AIO_LIFE_OPENAPI_ENABLED`（默认开启）时，服务端用 springdoc 的契约和真实 Spring MVC 映射建立操作目录。关闭后不注册这四个工具，专用工具和 MCP 技能继续可用。

下面是查询黑色衣物的 `tools/call` 参数。已知关键词可直接搜索，第二步和第三步使用上一步实际返回的标识。

```jsonl
{"name":"api_search","arguments":{"keyword":"衣物列表","module":"wardrobe"}}
{"name":"api_describe","arguments":{"operationId":"get_wardrobe_items"}}
{"name":"api_query","arguments":{"operationId":"get_wardrobe_items","query":{"keyword":"黑色"}}}
```

- `api_search` 只列出当前角色可通过 `api_query` 或 `api_write` 执行的操作。传空对象返回模块和可用操作数，省略空模块。传 `keyword` 或 `module` 时先过滤，再计算 `total` 和分页，`page/pageSize` 默认 1 和 10，每页上限 100。搜索不改变 `tools/list`。
- `api_describe` 提供单个可用操作的参数、请求体、响应和依赖的 Schema。只使用返回的 `tool`。管理员和普通用户均无法通过通用工具发现或调用登录、密钥、密码库、个人数据导出、凭据绑定、递归调用 MCP 等受限操作。普通用户也看不到管理操作。直接传入不可用的 `operationId` 查询详情或执行会被拒绝。
- `api_query` 只接受允许的 GET。`api_write` 处理允许的 POST、PUT、DELETE，包括预览、同步等动作。调用写工具前核对用户授权和目标。局部更新示例为 `{"name":"api_write","arguments":{"operationId":"put_wardrobe_items_id","path":{"id":"101"},"body":{"isPinned":0,"remark":null}}}`，其中 ID 仅为示例。省略字段、清空和写入零值遵循原接口契约。
- 参数按位置传入 `path`、`query` 和 `body`，重复查询键传数组。上传时传 `file: {name,contentType,base64}`，其余参数如 `bizType` 按契约放在 `query`。下载返回 `{contentType,base64}`。单文件限 1 MiB，JSON 响应限 4 MiB，过大时缩小范围或在应用内处理。
- 调用时只接收登记的 `operationId`，服务端确定 HTTP 方法及路径，检查最终匹配的 Controller，在进程内走 MVC 绑定、校验、鉴权和原业务逻辑。工具参数不得指定地址、请求头或调用者。AI 接入没有独立菜单锁，执行时校验目标业务及关联菜单锁。二级锁错误含 `code=2001` 和 `data.menuPath`。API Key 不继承登录会话解锁。
- 业务 JSON 需 HTTP 成功且 `code` 为整数 0，工具成功文本仅返回 `data` 的 JSON。失败检查 `isError` 和 `content`。写入没有明确成功结果时先核对数据，禁止自动重复提交。

`OpenApiIntegrationTest` 的目录覆盖用例在 `target/openapi/mcp-coverage.json` 输出按操作排序的清单，包含工具、管理员要求、文件类型及受限原因。此清单用于核对路由，实际访问仍逐次检查当前用户。

## 调试示例

### 2026-07-28 无状态协议

所有方法使用 `POST /api/mcp`。每次请求带有协议版本和客户端能力，无需 `initialize` 或 `Mcp-Session-Id`。以下示例使用本地服务专用凭据。将 `method` 改为 `skills/list` 可获取清单。读取正文时使用 `resources/read`，在 `params.uri` 与 `Mcp-Name` 中都填写技能 URI。

```bash
method=server/discover
curl --silent --show-error --fail-with-body http://localhost:45678/api/mcp \
  -H "Authorization: Bearer ${AIO_LIFE_API_TOKEN}" \
  -H 'Content-Type: application/json' -H 'Accept: application/json, text/event-stream' \
  -H 'MCP-Protocol-Version: 2026-07-28' -H "Mcp-Method: ${method}" \
  --data-binary @- <<JSON
{"jsonrpc":"2.0","id":1,"method":"${method}","params":{"_meta":{
  "io.modelcontextprotocol/protocolVersion":"2026-07-28",
  "io.modelcontextprotocol/clientInfo":{"name":"aio-life-example","version":"1"},
  "io.modelcontextprotocol/clientCapabilities":{}
}}}
JSON
```

### 会话协议（2025-11-25 及以前）

旧客户端先调用 `initialize`，按实际响应协商协议；若响应含 `Mcp-Session-Id`，后续请求必须携带该头和协商的 `MCP-Protocol-Version`，并发送 `notifications/initialized`。下方正文仅展示各请求形态，按服务返回补齐会话头；不要照搬独立 Query 服务的无会话假设。

客户端可以用 `GET /api/mcp` 建立独立 SSE 监听。蓝绿切换后，旧实例会主动结束监听，正在执行的 `POST` 工具调用仍可返回结果。会话保存在实例内，携带旧 `Mcp-Session-Id` 收到 HTTP 404 时，重新执行初始化并使用新会话建立监听。写入结果不明时先核实业务状态，避免重复提交。

#### 初始化

```bash
curl -X POST 'http://localhost:45678/api/mcp' \
  -H 'Content-Type: application/json' \
  -H 'Accept: application/json, text/event-stream' \
  -H 'Authorization: Bearer <token>' \
  -d '{
    "jsonrpc": "2.0",
    "id": 1,
    "method": "initialize",
    "params": {
      "protocolVersion": "2025-03-26",
      "capabilities": {},
      "clientInfo": {
        "name": "curl-client",
        "version": "1.0.0"
      }
    }
  }'
```

#### 查询工具列表

```bash
curl -X POST 'http://localhost:45678/api/mcp' \
  -H 'Content-Type: application/json' \
  -H 'Accept: application/json, text/event-stream' \
  -H 'Authorization: Bearer <token>' \
  -d '{
    "jsonrpc": "2.0",
    "id": 2,
    "method": "tools/list",
    "params": {}
  }'
```

#### 调用想法保存工具

此请求会新增业务数据，仅在明确需要保存时调用；测试使用隔离账号与虚构内容。

```bash
curl -X POST 'http://localhost:45678/api/mcp' \
  -H 'Content-Type: application/json' \
  -H 'Accept: application/json, text/event-stream' \
  -H 'Authorization: Bearer <token>' \
  -d '{
    "jsonrpc": "2.0",
    "id": 3,
    "method": "tools/call",
    "params": {
      "name": "thought_save",
      "arguments": {
        "content": "今天完成了 MCP 接入",
        "remark": "通过 streamable-http 验证了工具调用"
      }
    }
  }'
```

## 新增工具

1. 定义 `@McpToolProvider` 类，用 `@McpTool("工具说明")` 标记方法。方法名就是客户端调用的工具名。
2. 方法只接受零个参数或一个 DTO。DTO 字段使用 `@McpDescription` 和实际需要的校验注解，未指定说明时沿用 `@Schema` 的描述。`McpToolRegistry` 扫描方法，由 `McpToolSchemaAdapter` 直接构建官方 SDK 的 `McpSchema.Tool` 和输入 Schema。
3. 复用已有 Service／Controller 业务规则，确保当前用户、菜单二级锁、逻辑删除及关联归属一致。
4. 通过 `tools/list` 核对名称及 Schema，并验证成功、错误、用户隔离和长 ID。源码注册成功不等于真实客户端或发布环境已验证。
