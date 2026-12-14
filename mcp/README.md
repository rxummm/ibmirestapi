# ibmirestapi-mcp

把 `ibmirestapi` 的 REST 接口包装成 MCP Server，供 AI 客户端（Claude Desktop、VS Code Copilot、OpenCode 等）调用。

- 运行时：Node.js 22.17+
- 传输：stdio
- 工具只转调 REST API，不直接访问 IBM i

## 安装

```powershell
cd D:\AS400\ibmirestapi\mcp
npm install
```

## 配置（环境变量）

| 变量 | 默认值 | 说明 |
|---|---|---|
| `IBMI_API_URL` | `http://localhost:8080` | REST API 地址 |
| `IBMI_CLIENT_ID` | `ai-agent` | 调用方 client id |
| `IBMI_CLIENT_SECRET` | `change-me-ai` | client secret（生产用环境变量注入） |
| `IBMI_SCOPE` | `ibmi.read` | 申请的 scope |
| `IBMI_TIMEOUT_MS` | `15000` | 单次请求超时 |

## 工具

| 工具 | 需要 scope | 服务器能力 |
|---|---|---|
| `list_servers` | `ibmi.read` | 所有 |
| `get_system_info` | `ibmi.read` | 所有 |
| `list_libraries` | `ibmi.read` | 所有 |
| `list_tables` | `ibmi.read` | 所有 |
| `query_table` | `ibmi.read` | 所有（表需在白名单） |
| `list_orders` | `orders.read` | `orders` |
| `list_customers` | `customers.read` | `customers` |

## 运行与测试

```powershell
# 直接启动（stdio，通常由 AI 客户端拉起）
node src/index.js

# 冒烟测试（需要 API 已在 8080 运行）
node test/smoke.mjs
```

## 客户端配置

见 `../docs/MCP.md`。
