# MCP Streamable HTTP 接入说明

## 端点信息

- MCP 端点：`/api/mcp`
- 传输协议：`streamable-http`
- 认证方式：复用现有接口认证
  - `Authorization: Bearer <token>`
  - 或 `Authorization: Bearer <api-key>`

## 工具目录与结果

当前源码包含 18 个工具，覆盖时迹、待办、闪念、首页卡片、阅读、观影、目标、纪念日、B 站及豆瓣想读／想看；完整清单和现存契约差异见[接口范围](../../../docs/需求/MCP接口需求方案.md)。实际部署版本通过 `tools/list` 发现并读取 `inputSchema`，不把下方的想法示例视为唯一工具。

每次请求携带 Bearer 凭据，有 MCP 会话 ID 时一并发送。调用受二级锁保护的工具时，服务端按当前登录凭据对应的会话检查解锁，API Key 无法获得菜单解锁授权。客户端通过 `tools/call` 返回的 `isError` 和 `content` 检查业务结果。

可选参数没有显式默认值时保持省略，不将枚举第一项当作默认值。分页使用 `page/pageSize`；所有 ID 入参为字符串。`task_project_list` 和 `task_list` 按 `items/total` 翻页，默认第 1 页每页 10 条，上限 100 条。`task_save` 必填 `title`，省略 `projectId` 创建独立任务。调用 `task_update` 时传入任务字符串 `id`、数字 `version`，并至少提供 `title`、`status`、`priority`、`isStarred` 中的一项。两个写入工具都返回最新任务。新增时迹补记历史日期时需同时提供起止分钟。修改时迹时先通过 `time_record_queryByDateRange` 获取 ID，再调用 `time_record_update` 并提供要修改的字段。详细业务规则以工具说明和 `inputSchema` 为准。

## 调试示例

建议使用支持 Streamable HTTP 的 MCP 客户端。手动 curl 时先调用 `initialize`，按实际响应协商协议；若响应含 `Mcp-Session-Id`，后续请求必须携带该头和协商的 `MCP-Protocol-Version`，并发送 `notifications/initialized`。下方正文仅展示各请求形态，按服务返回补齐会话头；不要照搬独立 Query 服务的无会话假设。

### 初始化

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

### 查询工具列表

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

### 调用想法保存工具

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
