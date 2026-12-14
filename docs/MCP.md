# MCP 配置与 AI 调用

## 1. 架构

```
AI 客户端（Claude Desktop / Copilot / OpenCode）
        │  MCP（JSON-RPC，stdio）
        ▼
mcp/ 适配器（Node.js）
        │  HTTPS + JWT（client credentials）
        ▼
ibmirestapi（REST API）
        │  JDBC（jt400）
        ▼
IBM i / Db2 for i
```

MCP 适配器只做协议转换：每个 MCP 工具对应一个 REST 端点，不直接访问数据库。

## 2. 准备工作

1. API 已启动（默认 `http://localhost:8080`）。
2. 在 API 的 `application.yml` 里有一个 `ai-agent` client：
   ```yaml
   - id: ai-agent
     secret: ${IBMI_CLIENT_AI_SECRET:change-me-ai}
     scopes: [ibmi.read]
     servers: [US400CND, US400HKD]
   ```
3. MCP 适配器已安装：
   ```powershell
   cd D:\AS400\ibmirestapi\mcp
   npm install
   ```

## 3. 环境变量

| 变量 | 默认值 | 说明 |
|---|---|---|
| `IBMI_API_URL` | `http://localhost:8080` | REST API |
| `IBMI_TOKEN` | 无 | 短期 bearer token；设置后优先于 client credentials |
| `IBMI_CLIENT_ID` | `ai-agent` | 调用方 |
| `IBMI_CLIENT_SECRET` | `change-me-ai` | 生产环境用真实 secret |
| `IBMI_SCOPE` | `ibmi.read` | 建议 AI 只读 |
| `IBMI_TIMEOUT_MS` | `15000` | 超时 |

## 4. 可用工具

| 工具 | 调用的 REST 端点 | 需要 scope | 需要服务器能力 |
|---|---|---|---|
| `list_servers` | `GET /api/v1/servers` | `ibmi.read` | - |
| `get_system_info` | `GET /api/v1/servers/{id}/ibmi/system` | `ibmi.read` | - |
| `list_libraries` | `GET /api/v1/servers/{id}/ibmi/libraries` | `ibmi.read` | - |
| `list_tables` | `GET /api/v1/servers/{id}/ibmi/{lib}/tables` | `ibmi.read` | - |
| `query_table` | `GET /api/v1/servers/{id}/{lib}/{table}` | `ibmi.read` | -（表需白名单） |
| `find_object` | `GET /api/v1/servers/{id}/ibmi/libraries` + `GET /api/v1/servers/{id}/ibmi/{lib}/tables` | `ibmi.read` | -（最多扫描 5 个库） |
| `describe_table` | `GET /api/v1/servers/{id}/{lib}/{table}?page=0&size=1` | `ibmi.read` | -（表需白名单） |
| `list_orders` | `GET /api/v1/servers/{id}/orders` | `orders.read` | `orders` |
| `list_customers` | `GET /api/v1/servers/{id}/customers` | `customers.read` | `customers` |

## 5. 客户端配置

路径按绝对路径写，Windows 下注意双反斜杠。

### Claude Desktop

配置文件：
- Windows：`%APPDATA%\Claude\claude_desktop_config.json`
- macOS：`~/Library/Application Support/Claude/claude_desktop_config.json`

```json
{
  "mcpServers": {
    "ibmi": {
      "command": "node",
      "args": ["D:\\AS400\\ibmirestapi\\mcp\\src\\index.js"],
      "env": {
        "IBMI_API_URL": "http://localhost:8080",
        "IBMI_CLIENT_ID": "ai-agent",
        "IBMI_CLIENT_SECRET": "change-me-ai",
        "IBMI_SCOPE": "ibmi.read"
      }
    }
  }
}
```

### VS Code（Copilot）

`.vscode/mcp.json`（字段名随 VS Code 版本可能略有差异）：

```json
{
  "servers": {
    "ibmi": {
      "type": "stdio",
      "command": "node",
      "args": ["${workspaceFolder}\\mcp\\src\\index.js"],
      "env": {
        "IBMI_API_URL": "http://localhost:8080",
        "IBMI_CLIENT_ID": "ai-agent",
        "IBMI_CLIENT_SECRET": "change-me-ai",
        "IBMI_SCOPE": "ibmi.read"
      }
    }
  }
}
```

### OpenCode

`opencode.json`（项目根）：

```json
{
  "$schema": "https://opencode.ai/config.json",
  "mcp": {
    "ibmi": {
      "type": "local",
      "command": ["node", "D:/AS400/ibmirestapi/mcp/src/index.js"],
      "enabled": true,
      "environment": {
        "IBMI_API_URL": "http://localhost:8080",
        "IBMI_CLIENT_ID": "ai-agent",
        "IBMI_CLIENT_SECRET": "change-me-ai",
        "IBMI_SCOPE": "ibmi.read"
      }
    }
  }
}
```

## 6. AI 如何调用

1. 客户端启动 MCP 适配器（stdio）。
2. 适配器优先使用 `IBMI_TOKEN` 注入的短期 JWT；未设置时用 `ai-agent` 的 client 凭据向 `/api/v1/auth/token` 换取 JWT，并缓存到过期前。
3. AI 先调用 `list_servers`，得到服务器和能力。
4. 再按需调用 `list_libraries` → `list_tables` → `query_table`，或模块工具。
5. API 校验：JWT 签名、issuer、audience、过期、scope、服务器 ACL、模块能力、表白名单。
6. 出错时工具返回 `isError: true` 和错误文本，例如：
   ```
   IBM i API 404: MODULE_NOT_ENABLED_ON_SERVER: Module 'customers' is not enabled on server US400CND
   ```

## 7. 安全约定

- AI 默认只有 `ibmi.read`；写操作等审计完善后再授权。
- secret 通过环境变量注入，不要写进对话或提交到仓库。
- 不要把 JWT 贴进提示词；适配器自己管理。
- 工具参数会做 URL 编码，不能借路径穿越访问其他对象。

## 8. 已知问题

`npm audit` 报告 zod 3 的高危公告（GHSA-mrhx-c7xc-m3w5，超大集合导致内存耗尽）。当前 SDK 依赖 zod 3，暂不强制升级；我们的输入都是短字符串和小整数，风险很低。SDK 支持 zod 4 后可升级。
