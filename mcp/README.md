# ibmirestapi-mcp

把 `ibmirestapi` 的 REST 接口包装成 MCP Server，供 AI 客户端（Claude Desktop、VS Code Copilot、OpenCode 等）调用。

- 运行时：Node.js 22.17+
- 传输：stdio
- 工具只转调 REST API，不直接访问 IBM i

## 安装

从源码：

```powershell
cd D:\AS400\ibmirestapi\mcp
npm install
```

从 npm（发布之后）：

```powershell
# 全局安装，随后可直接运行 ibmi-rest-mcp
npm install -g ibmirestapi-mcp

# 或者不安装，直接运行
npx ibmirestapi-mcp
```

## 配置（环境变量）

| 变量 | 默认值 | 说明 |
|---|---|---|
| `IBMI_API_URL` | `http://localhost:8080` | REST API 地址 |
| `IBMI_TOKEN` | 无 | 短期 bearer token；设置后优先于 client credentials |
| `IBMI_CLIENT_ID` | `ai-agent` | 调用方 client id |
| `IBMI_CLIENT_SECRET` | `change-me-ai` | client secret（生产用环境变量注入） |
| `IBMI_SCOPE` | `ibmi.read` | 申请的 scope（仅 client credentials 方式使用） |
| `IBMI_TIMEOUT_MS` | `15000` | 单次请求超时 |

## 如何用短期 token 代替长期 secret

`IBMI_CLIENT_SECRET` 是长期凭据，放在 AI 客户端配置里风险较高。可以改成由调用方先换一个短期 JWT，再通过 `IBMI_TOKEN` 注入：

```powershell
# 1. 用 client credentials 换短期 token（scope 按需）
$body = "grant_type=client_credentials&client_id=ai-agent&client_secret=$env:IBMI_CLIENT_SECRET&scope=ibmi.read"
$token = (Invoke-RestMethod -Method Post -Uri "$env:IBMI_API_URL/api/v1/auth/token" `
  -ContentType "application/x-www-form-urlencoded" -Body $body).access_token

# 2. 只把 token 交给 MCP 客户端（不要同时设置 IBMI_CLIENT_SECRET）
$env:IBMI_TOKEN = $token
node src/index.js
```

也可以把用户登录拿到的用户 JWT 直接放进 `IBMI_TOKEN`，这样工具就以该用户的权限和可访问服务器运行。

注意：

- `IBMI_TOKEN` 一旦设置就优先使用，适配器不会再用 client credentials 换 token，也不会自动刷新。
- token 过期后 API 会返回 401，需要重新注入并重启客户端（或改用 client credentials 方式）。
- 不要把 token 写进提示词、提交到仓库或长期保存；优先用环境变量或客户端的安全配置项。

## 工具

所有工具都是只读的，只转调现有 REST 端点。

| 工具 | 需要 scope | 服务器能力 | 说明 |
|---|---|---|---|
| `list_servers` | `ibmi.read` | 所有 | 列出可用服务器与能力 |
| `get_system_info` | `ibmi.read` | 所有 | 数据库/驱动信息 |
| `list_libraries` | `ibmi.read` | 所有 | 列出库（schema） |
| `list_tables` | `ibmi.read` | 所有 | 列出某库的表/视图 |
| `query_table` | `ibmi.read` | 所有（表需在白名单） | 分页读取表数据 |
| `find_object` | `ibmi.read` | 所有 | 按名称片段搜索库/表，最多扫描 5 个库 |
| `describe_table` | `ibmi.read` | 所有（表需在白名单） | 返回列名与总行数（`page=0,size=1`） |
| `list_orders` | `orders.read` | `orders` | 订单模块 |
| `list_customers` | `customers.read` | `customers` | 客户模块 |

`find_object` 先调用 `list_libraries`，再只对匹配的库调用 `list_tables`；没有库名匹配时扫描前 5 个库，避免一次请求扫全库过慢。

`describe_table` 内部就是 `query_table(page=0, size=1)`，因此表必须在 API 白名单中，否则会返回错误。

## 运行与测试

```powershell
# 直接启动（stdio，通常由 AI 客户端拉起）
node src/index.js

# 语法检查
node --check src/index.js
node --check src/ibmiClient.js
node --check src/config.js

# 冒烟测试（需要 API 已在 8080 运行）
node test/smoke.mjs
```

## 发布前检查

版本保持在 `package.json` 的 `0.1.0`，确认以下内容后再发布：

```powershell
# 1. 语法检查
node --check src/index.js
node --check src/ibmiClient.js
node --check src/config.js

# 2. 查看会打进 tarball 的文件（应只包含 src/ 与 README/package.json 等）
npm pack --dry-run
```

`package.json` 中的 `repository.url` 目前是占位地址，发布前请替换成真实的 GitHub 仓库地址。

发布（确认无误后再手动执行，本仓库不自动发布）：

```powershell
npm publish
```

## 客户端配置

见 `../docs/MCP.md`。
