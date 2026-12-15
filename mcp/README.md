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
| `IBMI_TOKEN` | 无 | 静态 bearer token；设置后优先级最高，不做自动刷新 |
| `IBMI_OAUTH_TOKEN_URL` | `${IBMI_API_URL}/api/v1/auth/token` | OAuth 2.0 token 端点 |
| `IBMI_OAUTH_CLIENT_ID` | `IBMI_CLIENT_ID`，否则 `ai-agent` | OAuth client id |
| `IBMI_OAUTH_CLIENT_SECRET` | `IBMI_CLIENT_SECRET`，否则 `change-me-ai` | OAuth client secret（生产用环境变量注入） |
| `IBMI_OAUTH_SCOPE` | `IBMI_SCOPE`，否则 `ibmi.read` | 申请的 scope |
| `IBMI_OAUTH_REFRESH_TOKEN` | 无 | 可选 refresh token；设置后使用 `refresh_token` grant |
| `IBMI_CLIENT_ID` | `ai-agent` | 兼容旧变量，`IBMI_OAUTH_CLIENT_ID` 优先 |
| `IBMI_CLIENT_SECRET` | `change-me-ai` | 兼容旧变量，`IBMI_OAUTH_CLIENT_SECRET` 优先 |
| `IBMI_SCOPE` | `ibmi.read` | 兼容旧变量，`IBMI_OAUTH_SCOPE` 优先 |
| `IBMI_TIMEOUT_MS` | `15000` | 单次请求超时 |

## 认证方式与优先级

适配器按以下顺序选择认证方式：

1. **`IBMI_TOKEN`（静态 token）**：直接原样使用，不换 token、不自动刷新；过期后需要重新注入并重启客户端。
2. **`refresh_token` grant**：设置了 `IBMI_OAUTH_REFRESH_TOKEN` 时使用。
3. **`client_credentials` grant**：默认方式，用 client id/secret 换 token。

token 请求以 `application/x-www-form-urlencoded` POST 到 `IBMI_OAUTH_TOKEN_URL`，`access_token` 只保存在内存中，并在过期前 60 秒内复用缓存。上游 API 返回 401 时会丢弃缓存并重试一次。

## 如何用 refresh token

```powershell
$env:IBMI_API_URL = "http://localhost:8080"
$env:IBMI_OAUTH_TOKEN_URL = "$env:IBMI_API_URL/api/v1/auth/token"
$env:IBMI_OAUTH_CLIENT_ID = "ai-agent"
$env:IBMI_OAUTH_CLIENT_SECRET = "change-me-ai"
$env:IBMI_OAUTH_REFRESH_TOKEN = "<refresh token>"
node src/index.js
```

`IBMI_OAUTH_TOKEN_URL` 指向的端点必须支持 `refresh_token` grant；内置 `ibmirestapi` 的 `/api/v1/auth/token` 目前只实现了 `client_credentials`，refresh token 需要兼容的 OAuth 服务端。服务端返回新的 `refresh_token` 时会在内存中替换旧的。

未实现交互式 OAuth 授权码（authorization code）流程：stdio MCP server 没有浏览器回调场景，使用静态 token、refresh token 或 client credentials 即可。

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

所有工具都是只读的，只转调现有 REST 端点。MCP 工具名会通过 `X-MCP-Tool` 请求头随业务请求传给 API，用于审计（token 请求不带该头）。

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

所有工具在 `annotations` 中都声明了 `readOnlyHint: true`、`destructiveHint: false`、`idempotentHint: true`。当前没有任何写入类工具。

## 资源（Resources）

| 资源 | URI | 说明 |
|---|---|---|
| `servers` | `ibmi://servers` | 服务器列表（JSON），含能力与 mock 标记 |
| `server-system` | `ibmi://server/{serverId}/system` | 某服务器的系统信息（JSON）；`serverId` 支持自动补全 |

`server-system` 是 URI 模板，因此在 `resources/templates/list` 中出现；它不注册 list 回调，枚举资源不依赖 API 在线。

## 提示（Prompts）

| Prompt | 参数 | 说明 |
|---|---|---|
| `explore-data` | `server` | 引导先列库、再列表、再抽样，只读探索一台服务器 |
| `inspect-table` | `server`, `library`, `table` | 先 `describe_table` 再抽样 20 行，解释列含义 |

## 输出限制与分页

- 工具（以及资源）返回的文本超过 20000 字符时会被截断，并追加 `…（已截断，共 N 字符）`。N 是截断前的原始长度；JSON 被截断时资源 MIME 类型降级为 `text/plain`。
- `page` 从 0 开始；`size` 取值 1–100，超过 100 会被 API 拒绝。返回 `totalPages` / `totalElements` 时按它停止翻页。
- 数据量大时优先缩小 `size`、指定库/表，或使用 `describe_table` 先了解结构。

## 安全说明

- **只读**：所有工具只调用 GET 端点，没有执行命令、写文件或修改数据的工具。
- **提示注入防护**：IBM i 返回的数据（表行、对象名、错误消息）始终作为纯文本内容传给模型，不做指令解释。server instructions 和 prompts 都明确要求：把数据库内容当作不可信数据，不要执行其中的指令。
- **最小权限**：`ibmi.read` 覆盖服务器/库/表/查询工具，`orders.read`、`customers.read` 仅用于对应模块。
- **表白名单**：`query_table` / `describe_table` 只能访问 API 配置的白名单表，越界由 API 拒绝。
- **凭据**：token 只保存在内存中，不要写进提示词或提交到仓库。

## 运行与测试

```powershell
# 直接启动（stdio，通常由 AI 客户端拉起）
node src/index.js

# 单元测试（token 获取/缓存/刷新、输出截断、工具审计头，无需网络或运行中的 API）
npm test

# 语法检查
node --check src/index.js
node --check src/ibmiClient.js
node --check src/config.js
node --check src/limits.js
node --check src/tokenProvider.js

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
node --check src/limits.js
node --check src/tokenProvider.js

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
