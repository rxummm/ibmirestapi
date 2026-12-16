# IBM i REST API 项目设计方案

> 状态：初稿（方向约定）
> 更新日期：2026-12-13
> 适用范围：访问 IBM i (AS/400) 并对外提供 REST API 的项目
> 相关文档：`API_CONVENTIONS.md`、`ERROR_CODES.md`、`ADD_MENU_GUIDE.md`、`TABLE_WHITELIST.md`、`FRONTEND_TYPESCRIPT_MIGRATION.md`、`I18N_GUIDE.md`（i18n 配置）、`GO_LIVE_GUIDE.md`（上线部署）、`CONTROL_DB_REFERENCE.md`（控制库表与示例数据）、`DEPLOYMENT.md`、`DEVOPS.md`、`MCP.md`、`GITHUB.md`、`PERMISSION_MODEL.md`、`ADMIN_CONSOLE.md`、`USER_PORTAL.md`、`DESIGN_SYSTEM.md`、`WEB_UI_REFERENCE.md`、`TAGS_VIEW_SPEC.md`、`PAGINATION.md`、`IOPSDESK_GAP.md`、`PRODUCTION_CHECKLIST.md`、`CODE_REVIEW_20261216.md`；历史文档见 `archive/`。

---

## 1. 背景与目标

为其他系统和 AI 提供统一的 REST API，封装对 IBM i（Db2 for i、存储过程、可选程序调用）的访问。

目标：

1. 对外提供稳定、有文档、可鉴权的 HTTP/JSON 接口。
2. 同一套 API 同时服务：普通程序调用、AI/Agent 调用。
3. 技术栈在当前的 IBM i + Java 11 环境下可用，并且有清晰的升级路径。
4. 不把 IBM i 的复杂度和安全风险直接暴露给调用方。

非目标（当前阶段）：

- 不追求在 IBM i 本机运行最新框架。
- 不对外暴露任意 SQL 或任意 CL 命令。
- MCP 已确认需要，但作为 REST API 之上的适配层实现，不在本服务内直接访问 IBM i。

---

## 2. 环境与约束

| 项 | 现状 |
|---|---|
| IBM i 版本 | IBM i 7.5 |
| Java（IBM i 本机） | 仅 Java 11（已确认未安装 Java 17） |
| Java 17 可安装性 | 可装：`5770-JV1` Option 20，需 SF99955 第 5 级或更高 PTF，介质 B_GROUPx_05 |
| Java 17 路径 | `/QOpenSys/QIBM/ProdData/JavaVM/jdk17/64bit` |
| 数据库 | Db2 for i |
| 开发机 | Windows（项目目录 `D:\AS400\ibmirestapi`） |
| 部署位置 | IBM i（已确认） |
| 鉴权 | JWT（已确认） |
| MCP | 需要（已确认） |
| IBM i 服务器 | US400CN、US400HK、US400CND、US400HKD（可扩展，见第 10 节） |
| 测试环境 | US400CND |

硬约束：

- 服务若部署在 IBM i 上，当前只能使用 **Java 11**。
- Spring Boot 3.x 要求 Java 17，因此在 Java 11 环境下 **必须使用 Spring Boot 2.7.x**。
- 不能把 Spring Boot 3 编译成 Java 11/8 字节码运行（依赖本身是 Java 17 字节码）。

---

## 3. 总体架构

```
其他程序 ─────────────────┐
AI（直接调 REST）──────────┼──> REST API（Spring Boot 2.7 / Java 11）
AI（走 MCP）──> MCP 适配器 ─┘          │
              （Node/Python）          │ JDBC (jt400, HikariCP)
                                       ▼
                            IBM i / Db2 for i（多服务器，见第 10 节）
```

原则：

- **REST API 是唯一事实来源**，业务逻辑只在这里实现。
- **MCP 只是协议适配层**：把工具调用转成对 REST 的调用，不直接连 IBM i，不重复业务逻辑。
- AI 和普通程序走同一套接口和同一套鉴权体系，只是权限范围不同。

---

## 4. 技术选型

| 层面 | 选择 | 理由 |
|---|---|---|
| 运行时 | Java 11（IBM i 本机） | 当前唯一可用版本 |
| 框架 | Spring Boot **2.7.18** | 最后一个支持 Java 11 的版本 |
| Web | spring-boot-starter-web | 标准 MVC |
| 数据访问 | **MyBatis-Plus 3.5.x** | 避免 Hibernate 5→6 的升级痛点；Boot 3 只需换 starter |
| 连接池 | HikariCP（starter 自带） | |
| IBM i 驱动 | `net.sf.jt400:jt400` | IBM 维护，JDBC/程序调用/数据队列全覆盖 |
| 安全 | Spring Security 5.7，使用 `SecurityFilterChain` 写法 | 与 Security 6 的写法兼容，便于升级 |
| 文档 | springdoc-openapi-ui **1.8.0** | Boot 2 用 1.x；Boot 3 换 2.x |
| 监控 | spring-boot-starter-actuator | |
| 测试 | JUnit 5 + spring-boot-starter-test + spring-security-test | |

JDBC URL 示例：

```
jdbc:as400://<主机>/<库名>;prompt=false;translate binary=true
```

---

## 5. 项目结构约定

```
ibmirestapi/
├── docs/
│   ├── PROJECT_PLAN.md
│   ├── DEPLOYMENT.md
│   ├── MCP.md
│   └── GITHUB.md
├── api/                       # Spring Boot 后端（独立部署）
│   ├── pom.xml
│   └── src/
│       ├── main/
│       │   ├── java/com/example/ibmirestapi/
│       │   │   ├── IbmirestapiApplication.java
│       │   │   ├── config/          # Security、MyBatis-Plus、OpenAPI、连接池
│       │   │   ├── web/             # Controller（薄层：校验 + 调 service）
│       │   │   ├── service/         # 业务逻辑
│       │   │   ├── mapper/          # MyBatis Mapper 接口
│       │   │   ├── model/           # 实体 / DTO / 请求响应对象
│       │   │   ├── exception/       # 统一异常与错误码
│       │   │   └── security/        # 鉴权、审计
│       │   └── resources/
│       │       ├── application.yml
│       │       ├── mapper/          # MyBatis XML
│       │       └── db/              # SQL 脚本 / 存储过程调用说明
│       └── test/
├── mcp/                       # MCP 适配器（Node.js 22.17+）
│   ├── package.json
│   ├── src/
│   └── test/
└── web/                       # 可选：管理/测试控制台（以后再说）
    ├── package.json
    └── src/
```

约定：

- 构造器注入，禁止字段注入。
- Controller 不写业务逻辑、不 import `javax.servlet.*`。
- 业务代码尽量不出现 `javax.*`，为 `jakarta.*` 迁移做准备。
- 配置集中放 `application.yml`，敏感信息用环境变量。

---

## 6. API 设计约定

1. **路径版本化**：`/api/v1/...`
2. **资源命名**：名词复数，如 `/api/v1/orders`。
3. **分页**：`page`（从 0 开始）、`size`、`sort`，返回统一分页结构。
4. **统一响应**：
   ```json
   { "code": "OK", "message": "success", "data": {}, "traceId": "..." }
   ```
5. **统一错误码**：业务码 + HTTP 状态码，错误信息不暴露内部堆栈。
6. **OpenAPI 必须保持完整**：`/v3/api-docs`、Swagger UI。AI 和代码生成都依赖它。
7. **幂等性**：写操作支持幂等键（`Idempotency-Key`）。
8. **时间与编码**：UTF-8，时间用 ISO-8601 带时区。

起步 API 清单：

| 分类 | 端点 | 说明 |
|---|---|---|
| 元数据 | `GET /api/v1/ibmi/system` | 系统名、版本、序列号 |
| | `GET /api/v1/ibmi/libraries` | 库列表 |
| | `GET /api/v1/ibmi/{lib}/tables` | 表列表 |
| 数据 | `GET /api/v1/{lib}/{table}` | 分页查询 |
| | `POST /api/v1/query` | 受控查询（仅 SELECT、参数绑定、限行数） |
| 存储过程 | `POST /api/v1/procs/{schema}/{name}` | 调用并返回结果集 |
| 程序调用 | `POST /api/v1/programs/{lib}/{pgm}` | 可选，白名单 |
| 运维 | `GET /actuator/health` | 健康检查 |

第一批实现顺序（建议）：

1. `GET /actuator/health`、`GET /api/v1/ibmi/system`：验证到 IBM i 的连接。
2. `GET /api/v1/ibmi/libraries`、`GET /api/v1/ibmi/{lib}/tables`：让调用方了解可用数据。
3. `GET /api/v1/{lib}/{table}`：只读分页查询（白名单 + 参数绑定）。
4. `POST /api/v1/procs/{schema}/{name}`：调用存储过程。
5. 选一个真实业务场景（只读）打通全链路，如客户、物料或库存查询；写操作等鉴权和审计完善后再做。

红线：

- 不提供任意 SQL、任意 CL 命令、任意 IFS 写入接口。
  - 含义：不是禁止执行 SQL，而是禁止执行“调用方传入的” SQL/CL/路径。SQL 由本项目代码（Mapper/Service）定义，调用方只提供值。
- 表名、列名、程序名一律白名单校验（标识符无法参数绑定，白名单是唯一防线）。
- 所有值参数用 `PreparedStatement` / MyBatis `#{}` 绑定，禁止 `${}` 拼接。
- 即使是“通用查询”，也只接受结构化条件（白名单表/列/操作符 + 绑定值），不接受 SQL 字符串。

---

## 7. IBM i 访问约定

- 使用 jt400 JDBC，配合 HikariCP 连接池。
- 数据库账号按最小权限：查询用只读账号；写操作单独授权。
- 对象名统一大写，使用库（schema）限定名。
- MyBatis-Plus 分页使用 `PaginationInnerInterceptor(DbType.DB2)`，需在目标 IBM i 上实测。
- 主键：优先使用表自身生成的键，避免应用层猜测。
- 类型映射（`DECIMAL`、`TIMESTAMP`、`DATE`、`GRAPHIC/DBCLOB`）必要时写自定义 `TypeHandler`。
- 程序调用（`ProgramCall`）仅在明确需求时启用，按程序白名单。

---

## 8. 安全与鉴权约定

- 传输：全程 HTTPS，TLS 终止在反向代理或应用内。
- 鉴权方式：**自建签发 JWT（OAuth2 client credentials）**。
  - 令牌端点：`POST /api/v1/auth/token`
    - 参数：`grant_type=client_credentials`、`client_id`、`client_secret`、可选 `scope`
    - 响应：`access_token`、`token_type=Bearer`、`expires_in`、`scope`
  - 调用方注册：`client_id` + 密码哈希（BCrypt）+ 允许的 scope + 启用状态，存表或配置。
  - 签名算法：默认 **RS256**（私钥签发、公钥验证，便于以后多服务校验）；只有本服务验证时可接受 HS256。
  - Claims：`iss`、`sub`（client_id）、`aud`（本 API）、`iat`、`exp`（30–60 分钟）、`jti`、`scope`。
  - Scope：`ibmi.read`（查询/元数据）、`ibmi.write`（写操作/有副作用的存储过程）、`ibmi.admin`（管理、程序调用）。AI/MCP 默认只给 `ibmi.read`。
  - 撤销：短有效期 + 禁用 client；确有需要再按 `jti` 做黑名单。
  - 密钥：私钥放密钥管理/环境变量，公钥交给资源服务器，带 `kid` 便于轮换。
  - 令牌端点要限流，并记录失败尝试。

令牌请求/响应示例：

```http
POST /api/v1/auth/token
Content-Type: application/x-www-form-urlencoded

grant_type=client_credentials&client_id=order-system&client_secret=****&scope=ibmi.read
```

```json
{ "access_token": "eyJ...", "token_type": "Bearer", "expires_in": 1800, "scope": "ibmi.read" }
```

调用方注册表示例：

| CLIENT_ID | SECRET_HASH | ALLOWED_SCOPES | ENABLED |
|---|---|---|---|
| order-system | `$2a$...` | ibmi.read, ibmi.write | Y |
| ai-agent | `$2a$...` | ibmi.read | Y |
- 资源服务器校验：签名、`iss`、`aud`、`exp`、`scope`；接口用 `hasAuthority("SCOPE_ibmi.read")` 之类控制。
- 权限分域：只读、写、管理三类 scope；AI 默认只读。
- 审计：记录来源（程序/AI）、用户、接口、参数摘要、traceId。
- 凭据不落代码：环境变量 / 密钥管理。
- 管理端口（如 IWS 的 2001）只在内网开放。
- 对 `query`、`program call` 这类高权限接口单独限流和二次授权。

---

## 9. 部署方案

以下方案按推荐顺序排列；当前已确认部署在 IBM i，因此默认执行方案 B。

### 方案 A（推荐，长期）：服务部署在 IBM i 之外
- Linux/Windows/容器上运行 Java 17/21 + Spring Boot 3。
- IBM i 只作为数据源（jt400 JDBC）。
- 优点：升级、监控、CI/CD 正常；不受 IBM i JVM 版本限制。
- 前提：网络连通、延迟可接受。

### 方案 B（必须部署在 IBM i 时）：Spring Boot 可执行 JAR
- JAR 放 IFS（如 `/home/app/app.jar`）。
- 启动脚本设置 job 级 `JAVA_HOME`，不要改系统全局。
- 通过 `SBMJOB` + 作业描述运行；用 Service Commander（`sc`）或 `ADDJOBSCDE` 管理启停。
- 日志写 IFS 并轮转，`-Xmx` 限制内存。

### 方案 C：WAR 部署到 IWS
- 需 `5770-DG1`，管理界面 `http://<主机>:2001`。
- 实例运行于 `QHTTPSVR` 子系统，随 HTTP 服务器启停。
- 适合需要官方支持和集中管理的场景。

已确认部署在 IBM i 上。默认采用 **方案 B（IFS 可执行 JAR）**；如需官方托管式部署和管理界面，再评估方案 C（IWS）。方案 A 保留为未来升级 Java 17/21 时的备选。

详细步骤（目录、配置、启动脚本、作业、自启动、验证、升级回滚）见 `docs/DEPLOYMENT.md`。

---

## 10. 多服务器设计（US400CND / US400HKD 等）

目标：同一套 API 访问多台 IBM i；通用能力共享，专属能力按服务器启用。

### 10.1 API 约定

- `serverId` 放在路径中：
  - `GET /api/v1/servers`：列出服务器及能力
  - `GET /api/v1/servers/{serverId}/ibmi/libraries`
  - `GET /api/v1/servers/{serverId}/ibmi/{lib}/tables`
  - `GET /api/v1/servers/{serverId}/{lib}/{table}?page=0`
  - `GET /api/v1/servers/US400CND/orders`（专属模块）
  - `GET /api/v1/servers/US400HKD/customers`
- 不支持的模块返回 404 或 403，错误码 `MODULE_NOT_ENABLED_ON_SERVER`。
- 不使用请求头（如 `X-IBM-i-Server`）做路由：文档和排错都不友好。

### 10.2 服务器注册表

```yaml
ibmi:
  servers:
    US400CND:
      host: 10.0.0.11
      username: ${US400CND_USER}
      password: ${US400CND_PASS}
      default-library: ORDERLIB
      capabilities: [core, orders]
      pool-size: 5
    US400HKD:
      host: 10.0.0.12
      username: ${US400HKD_USER}
      password: ${US400HKD_PASS}
      default-library: CUSTLIB
      capabilities: [core, customers]
      pool-size: 5
```

- 每个服务器一个 Hikari 连接池，启动时创建，禁止按请求建池。
- 凭据放环境变量/密钥管理。
- `capabilities` 决定该服务器能调用的模块。

### 10.3 数据源路由

- `AbstractRoutingDataSource` + ThreadLocal `ServerContext`。
- 过滤器/拦截器解析 `{serverId}`：存在、启用、调用方有权限 → 写入上下文。
- 必须在 `@Transactional` 开启前设置（事务开始后连接已绑定）。
- MyBatis / MyBatis-Plus 不需要按服务器各写一套 Mapper。

### 10.4 模块化

```
module/core/       通用：system info、libraries、tables、通用查询（所有服务器）
module/orders/     订单（US400CND）
module/customers/  客户（US400HKD）
```

- 自定义注解 `@RequiresCapability("orders")`，拦截器检查目标服务器是否启用。
- 新增服务器只加配置；新增业务只加模块包。

### 10.5 同模块 SQL 差异

- 优先统一表结构。
- 确有差异：模块内按服务器提供不同 Mapper XML，或收敛到统一存储过程。
- 避免在业务代码里散落 `if (serverId.equals(...))`。

### 10.6 鉴权与审计

- JWT scope 决定“能做什么”；服务器 ACL 决定“能在哪台做”。
- JWT 增加 `servers` claim，或服务端维护 client → server ACL 表。
- `orders.read`、`customers.read` 等按服务器授权；AI 默认只读。
- 审计日志必须包含 `serverId`。

### 10.7 MCP 映射

- 首选一个 MCP 适配器，工具带 `server` 参数：`query_table(server, lib, table)`、`get_orders(server)`。
- 需要强隔离时，再按服务器拆多个 MCP Server。

### 10.8 部署形态

| 方案 | 优点 | 缺点 |
|---|---|---|
| A. 单实例 + 运行时路由（先做） | 一套代码/鉴权/文档；加服务器只加配置 | 故障域较大 |
| B. 每服务器一个实例 + 共享 common 库 | 隔离强 | 部署和配置翻倍 |

先做 A，某台服务器有隔离要求（不同网段、不同客户）时再拆。

### 10.9 落地顺序

1. 服务器注册表 + 每服务器连接池
2. `ServerFilter` + 路由数据源
3. 通用模块（libraries / tables / 通用查询）
4. 能力注解 + 第一个专属模块（订单或客户）
5. JWT 的 server ACL + 审计
6. MCP 工具加 `server` 参数

---

## 11. 多项目集成与工作区结构

原则：**ibmirestapi 是独立的纯后端服务**，其他项目（如测试项目 ibmiops，未来还会有更多消费方）各自独立，通过 HTTP + OpenAPI 集成，不共享代码和数据库。

### 11.1 工作区结构

```
D:\AS400\
├── ibmirestapi\          # API 平台（monorepo）
│   ├── api\              # 后端服务，独立部署
│   ├── mcp\              # MCP 适配器（Node.js）
│   ├── web\              # 可选：管理/测试控制台
│   └── docs\             # 设计文档
├── ibmiops\              # 独立测试项目（替代 AAA/BBB/CCC 作为消费方）
│   ├── ibmiops-backend\
│   └── ibmiops-frontend\
```

- ibmirestapi 不包含业务前端；测试用 Swagger UI、curl、Postman 或自动化测试。
- `web/` 是 API 管理员用的管理台（设计见 `docs/ADMIN_CONSOLE.md`），不是业务前端。
- 每个消费项目自行决定是否前后端分离。
- `api` 和 `web` 放在同一个仓库（monorepo），但**各自独立构建、独立部署**；web 只在确实需要“管理/测试控制台”时才做。
- CI 按目录过滤（只构建有变更的子项目），互不影响。
- ibmiops 与 `ibmirestapi` 平级，是独立的测试消费项目，用于验证 `api` 的实际调用。
- ibmiops 技术栈：BFF 为 Spring Boot 2.7.18 / Java 11（与 API 一致）；前端为 Vue 3 + Vite + Element Plus。

### 11.2 调用关系

```
ibmiops 前端 ──> ibmiops 后端 ──┐
其他消费项目 ──> 各自后端 ───────┼──> ibmirestapi ──> IBM i
```

- 消费项目的**后端**调用 ibmirestapi，前端不直连。
- ibmirestapi 是唯一持有 IBM i 凭据的服务。
- 例外：若未来直接服务公网浏览器，必须使用 OIDC 短时效用户 token，并做用户级授权。

### 11.3 凭据与权限边界

| 角色 | 持有 | 不持有 |
|---|---|---|
| ibmirestapi | IBM i 主机、账号密码、库表权限 | — |
| ibmiops / 其他消费项目 | 自己的 `client_id/secret`（只能换 JWT） | IBM i 账号、JDBC 直连 |
| 各项目前端 | 自己后端的 session | IBM i 凭据、ibmirestapi 的 secret |
| AI / MCP | 只读 JWT | IBM i 账号 |

- 每个消费项目一个 client，独立 scope 和服务器 ACL。
- 最终用户登录由各项目负责，ibmirestapi 不感知其登录体系。
- 需要用户级审计时，由可信后端传递受信请求头或 claim（如 `X-End-User`），浏览器不能直接传。

### 11.4 契约与版本

- OpenAPI（`/v3/api-docs`）是对外契约。
- 路径版本化 `/api/v1`；只做向后兼容的增加，废弃要有过渡期和 changelog。
- 消费方需要 DTO/客户端时，从 OpenAPI 生成代码，不共享内部 jar。

### 11.5 CORS

| 调用方 | 需要 CORS 吗 |
|---|---|
| 消费项目后端（服务器到服务器） | 不需要 |
| 消费项目前端直连 ibmirestapi | 需要（不推荐） |
| Swagger UI（同源） | 不需要 |
| 将来的管理控制台 | 需要 |

### 11.6 消费方工程约定

- 设置超时；只对幂等请求重试；必要时加熔断。
- 按需缓存只读查询结果。
- 不在消费项目（如 ibmiops）里复制 IBM i 业务逻辑，只调用 API。
- 通过 OpenAPI 生成客户端，接口变更时编译期暴露问题。

---

## 12. MCP / AI 接入约定

- MCP 已确认需要，但仍是协议适配层，不是业务核心。
- 已实现：`mcp/`（Node.js + 官方 TypeScript SDK，stdio），工具转调 REST；配置、工具清单和 AI 调用方式见 `docs/MCP.md`。
- 官方 MCP Java SDK 要求 Java 17，因此在 Java 11 服务中：
  - 优先用 **Node.js 或 Python 写独立 MCP 适配器**，转调 REST API；
  - 或手写轻量 JSON-RPC 客户端（MCP 本质是 JSON-RPC 2.0）。
- 官方 IBM i MCP Server（`@ibm/ibmi-mcp-server`）是 Node.js，需 Node 22.17+，通过 IBM i 上的 Mapepire（端口 8076，`yum install mapepire-server`）执行 SQL。
- MCP 工具与 REST 端点一一对应，不在 MCP 层直接访问数据库。工具命名示例：`get_system_info`、`list_tables`、`query_table`、`call_procedure`。
- AI 客户端清单待确认（如 Claude Desktop、VS Code Copilot、OpenCode 等）。MCP 适配器可以部署在 IBM i 的 PASE（需要 Node.js 22.17+），也可以部署在外部机器。

---

## 13. 升级计划（Java 11 → 17，Boot 2.7 → 3.x）

### 阶段 0：现在（Java 11 / Boot 2.7）
- [ ] 建项目骨架：pom、目录结构、示例接口
- [ ] 接入 jt400 + MyBatis-Plus
- [ ] Security（SecurityFilterChain）、统一异常、OpenAPI、审计
- [ ] 部署到 IBM i（IFS JAR 或 IWS）并跑通

### 阶段 1：为升级做准备（持续）
- [ ] 业务代码不引入 `javax.*`
- [ ] Security 全部使用 `SecurityFilterChain` bean
- [ ] Controller 保持薄层，依赖最小化
- [ ] 测试覆盖核心接口
- [ ] 第三方库只选同时有 javax/jakarta 版本、且持续维护的
- [ ] 记录所有版本号与来源

### 阶段 2：启用 Java 17（运维，一次性）
- [ ] 申请权限与维护窗口
- [ ] SF99955 打到第 5 级以上
- [ ] 从介质/ESS 安装 `5770-JV1` Option 20
- [ ] 安装最新 Java PTF 组
- [ ] job 级测试 `JAVA_HOME=/QOpenSys/QIBM/ProdData/JavaVM/jdk17/64bit`
- [ ] 验证无误后再考虑系统级设置
- 注意：装 17 后默认 JVM 优先级会变化，可能影响机器上其他 Java 应用

### 阶段 3：迁移到 Spring Boot 3.x
- [ ] `javax.*` → `jakarta.*`（OpenRewrite `rewrite-spring` 批量处理）
- [ ] Spring Security 5 → 6（移除 `WebSecurityConfigurerAdapter`、`antMatchers` 等）
- [ ] springdoc 1.x → 2.x
- [ ] MyBatis-Plus：`mybatis-plus-boot-starter` → `mybatis-plus-spring-boot3-starter`
- [ ] Tomcat 9 → 10（Jakarta 容器）
- [ ] 处理配置属性重命名（可用 `spring-boot-properties-migrator` 临时排查）
- [ ] 回归测试全部通过后上线

### 升级完成标准
- [ ] Java 17 运行时
- [ ] Spring Boot 3.x
- [ ] 所有测试通过
- [ ] OpenAPI 文档无回归
- [ ] 启停脚本、部署文档同步更新

---

## 14. 主要风险

| 风险 | 影响 | 对策 |
|---|---|---|
| Spring Boot 2.7 已停止免费支持 | 安全漏洞无免费修复 | 计划在 1 年内迁移；必要时购买商业支持 |
| IBM i 无法装 Java 17 | 长期锁定 Boot 2.7 | 提前申请安装；或改用外置部署 |
| javax → jakarta 迁移面大 | 升级工期 | 从现在起隔离 `javax`、写测试、用 OpenRewrite |
| 暴露高权限查询/命令接口 | 严重安全事故 | 白名单、只读账号、参数绑定、审计、限流 |
| IBM i 上 JVM 内存/性能有限 | 服务不稳定 | `-Xmx` 限制、压测、连接池调优 |
| 自装非官方 JDK | 无支持 | 生产环境禁止，只用正式 LPP |
| 默认 JVM 优先级被改变 | 影响既有应用 | 用 job 级 `JAVA_HOME` |

---

## 15. 决策记录与待补充事项

### 已确认

| 问题 | 结论 |
|---|---|
| 部署位置 | IBM i（默认方案 B：IFS 可执行 JAR） |
| 鉴权 | JWT，自建签发（client credentials） |
| MCP | 需要 |
| 测试环境 | US400CND |
| IBM i 连接信息 | 按业务需求提供 |
| 多服务器 | 支持：通用模块 + 按服务器启用专属模块（见第 10 节） |
| 项目结构 | ibmirestapi 独立纯后端（api/web monorepo）；消费方独立，如测试项目 ibmiops，通过 JWT + HTTP 调用（见第 11 节） |
| 管理台登录 | 使用 IBM i（AS400）账号验证；不检查 *SECADM，管理台仅对管理员开放 |
| API 管理台改密 | 管理员重置他人密码，连接账号需 *SECADM |
| ibmiops 改密 | 本人改密，需当前密码 |
| ibmiops client ACL | 四台服务器全部授权 |
| 管理台服务器选择 | 管理 token 覆盖全部已注册服务器，重置页可下拉切换 |
| ibmiops | 已下线；功能迁入 5174「工具」分组，代码保留不再部署 |
| 用户门户 | 新建独立项目 `ibmiportal`（最终 C 方案：按用户/组精细菜单权限，见 `USER_PORTAL.md`） |

### 待补充

- [ ] MCP 的 AI 客户端有哪些（Claude Desktop、VS Code Copilot、OpenCode 等）？MCP 适配器部署在 IBM i PASE 还是外部？
- [ ] CI/CD 工具是什么（GitHub Actions、Jenkins、其他）？代码仓库在哪里？
- [ ] 生产 IBM i 系统名是什么？US400CND 是否为测试机？
- [ ] 各业务对应的目标库、表、只读/读写账号。
- [ ] 第一批真实业务场景是哪一个（客户 / 物料 / 库存 / 订单 …）？
- [ ] 数据量级、并发与响应时间要求（SLA）。
- [ ] 是否已申请安装 Java 17（`5770-JV1` Option 20）？

---

## 16. 里程碑

| 里程碑 | 内容 | 状态 |
|---|---|---|
| M0 | 设计方案确认（本文档） | 完成 |
| M1 | 项目骨架 + 示例接口跑通 | 完成（mock 环境） |
| M2 | 鉴权、审计、OpenAPI 完整 | 完成 |
| M3 | 部署到 IBM i（US400CND 测试环境） | 待开始（需要 IBM i 访问） |
| M4 | 业务 API 第一批 | 进行中（orders / customers 示例模块） |
| M5 | Java 17 安装完成 | 待开始 |
| M6 | Spring Boot 3 迁移完成 | 待开始 |
| M7 | MCP 适配器 | 完成（stdio，工具转调 REST） |
| M8 | ibmiops 测试控制台（BFF + Vue） | 完成（本地 mock 联调） |
| M9 | 管理台（AS400 登录 + 改密） | 设计中（见 `ADMIN_CONSOLE.md`） |
| M10 | web 前端 UI 体系（主题/i18n/布局/公共组件） | P0 完成（两个前端，见 `WEB_UI_REFERENCE.md`） |

---

## 17. 当前实现状态（2026-12-14）

| 组件 | 验证结果 |
|---|---|
| `ibmirestapi/api` | 6/6 集成测试通过；HTTP 冒烟测试通过；Swagger UI 返回 200 |
| `ibmiops-backend` | 4/4 测试通过；与 API 联调通过（含 404 负向用例） |
| `ibmiops-frontend` | `npm ci` 0 漏洞；`npm run build` 通过；三端代理联调通过 |
| `mcp/` | 7 个工具注册成功；`list_servers` / `list_libraries` / `list_orders` 调用成功；不支持模块时返回 `isError` |
| 本地 CI（`ci.ps1`） | 全部步骤通过 |

尚未验证（需要真实 IBM i 环境）：

- jt400 连接真实 Db2 for i；
- 在 IBM i 的 Java 11 上运行；
- PASE 部署、作业与自启动；
- Mapepire / Node.js 在 IBM i 上的 MCP 运行。

---

## 18. 下一步计划

### 近期已完成

- 多服务器 API、JWT、管理台、用户门户、MCP
- C 方案菜单权限（`ACCESS_GRANT` 三值模型）、申请/审批/撤回/取消
- 批量授权、keyset 游标分页、Excel 导出/导入
- 日历管理（农历/节假日展示 + 写入 IBM i 表）

### P0：上线前必须处理

1. **固定 JWT RSA 密钥**：当前重启会重新生成，所有会话失效。
2. **client secret 强制 BCrypt**：代码已兼容哈希，配置仍可明文。
3. **登录/改密限流前移**：应用层限流为单实例内存实现，反向代理再加一层。
4. **`*SECADM` 账号治理**：专用账号、只用于改密、凭据进密钥管理、定期轮换。
5. **审计保留策略**：`AUDIT_LOG` 归档、清理、导出。
6. **HTTPS + 安全响应头**：HSTS、CSP，门户 Cookie 加 `Secure`。
7. **IBM i 部署脚本**：`start.sh`、Service Commander、日志轮转、升级回滚。
8. **控制库备份/恢复**。

### P1：功能缺口

9. 管理台 Client 写操作（新建、禁用、轮换 secret、scope/ACL 编辑）。
10. 服务器注册表 CRUD（依赖配置迁库）。
11. 菜单定义管理（`MENU` 维护界面）。
12. 审计详情与 traceId 联动、导出。
13. 用户通知中心（审批结果）。
14. 审批人名单（primary / fallback）。
15. 门户保存筛选条件、URL 同步。
16. 可访问性（键盘导航、aria、对比度）。
17. MCP：OAuth token 获取（refresh token / client credentials）已实现；**交互式授权码流程未做**；**npm 实际发布未执行**；更多工具（存储过程、IFS 只读）未做。
18. 配置迁库（`ADMIN_CONSOLE.md` 第 10 节）。

### P2：工程化

19. Playwright E2E（登录 → 申请 → 审批 → 菜单变化）；**尚未接入 CI**（仅有说明文档）。
20. 基于 OpenAPI 的契约测试 / 前端客户端生成。
21. 覆盖率报告 + 依赖漏洞扫描进 CI。
22. Micrometer/Prometheus 指标与结构化日志。
23. 元数据缓存、慢查询日志、连接池调优。
24. 版本化发布（tag、CHANGELOG、Release Notes）。

### 下一轮候选（新增）

- ✅ **下线 5173 / 8081**：数据浏览、通用查询、模块测试已迁入 5174 的“工具”分组；Swagger + `.http` 作为测试手段保留。
- `.http` 示例已在 `api/http/examples.http`。
- 共享组件包 `@ibmi/ui`：**保留在 `D:\AS400\ibmi-ui` 作为参考实现**，不接入、不复制，也不引入 registry / submodule / monorepo；后续 `web` 与 `portal` 的公共组件保持尽量一致、各自维护。
- 文档站放入 5174（仅管理员）。
- 移动/平板适配（暂缓）。
- **管理台菜单动态化**：现状是 5174 的侧边栏与路由都是静态代码，`MENU` / `ACCESS_GRANT` 只驱动门户（5175）。建议后续采用**混合模式**：路由保持静态注册，侧边栏显示/排序/隐藏由后端菜单配置驱动，关键页面（登录、权限管理、服务器）保留静态兜底，避免配置错误锁死入口。完全动态化还需要管理台权限来源与安全兜底设计。**当前保持现状。**

### 已完成批次

- API：固定 JWT 密钥、控制库事务、权限即时失效、限流/幂等/ETag、用户偏好、TOTP MFA、索引、结构化日志、运行时设置（`APP_SETTING`）、jt400 加固（SSL / 密码缓存 / 连接池参数 / 调用日志 / 命令白名单）
- web：ESLint/Prettier、偏好持久化、MFA 界面、错误边界、表单草稿
- portal：ESLint/Prettier、偏好持久化、错误边界、表单草稿、附件预览
- MCP：resources/prompts、工具注解、输出截断、注入防护、工具级审计
- Java Checkstyle、双 token + kid 轮换、控制库 DDL 版本化迁移、通知 SSE、告警规则

### 仍未完成

- MCP 交互式 OAuth（远程多用户 MCP 时再做）
- MCP npm 发布（需要 npm 账号与包名）
- 真实 IBM i 验证（jt400、QSYCHGPW、PASE、currentSchema）
- 移动/平板适配（暂缓）

### 硬编码与数据治理（已完成，mock 账号除外）

- [x] **节假日数据迁到后端**：控制库 `HOLIDAY` 表 + 2026 种子数据，`GET /api/v1/calendar/holidays` 与管理接口；门户经 BFF 读取，静态表和 `chinese-days` 已删除。
- [x] **周视图基准日期**：改为由目标日期计算当周周一。
- [x] **状态枚举去重**：统一使用 `constants/dict.ts`。
- [x] **每页条数常量**：抽出 `constants/pagination.ts`。
- [x] **后端表名硬编码**：`app.tables.*` + `DynamicTableNameInnerInterceptor`。
- [x] **写权限集合硬编码**：`MENU.REQUIRES_WRITE_GROUP` 元数据化，删除 `WRITE_PERMISSIONS`。
- [x] **主题色板**：移入 `theme.css` 作为 token。
- [ ] **mock 账号/默认 secret**：已在生产清单中，上线前删除。
- [x] **IBM i 用户组**：`GroupResolver`（mock 配置 / jt400 主组+补充组，失败回退配置）。

### 后续技术项（迁移完成后处理）

- [ ] **MyBatis XML mapper**：如果后续出现复杂 SQL（多表连接、报表），改用 XML mapper；目前全部是 BaseMapper + QueryWrapper 与 JdbcTemplate。
- [ ] **导出全部 SQL 语句清单**：先生成 `docs/SQL_CATALOG.md`，建议方案：
  1. 测试期挂一个 MyBatis 拦截器 + JdbcTemplate 数据源代理（或 p6spy），把实际执行的 SQL 收集到文件；
  2. 跑全量测试后去重（去掉参数值，保留 `?` 占位），按来源（Mapper / 控制库 / 通用查询）分组；
  3. DDL 单独从 `db/control/V*.sql`、`mock/*.sql` 汇总；
  4. MyBatis-Plus 自动生成的 CRUD 无法静态枚举，按 Mapper/实体记录其生成规则（如 `selectById` → `SELECT ... FROM ORDERLIB.ORDERS WHERE ORDER_ID=?`）。

### 不建议现在做

- **角色（Role）体系**：组 + 授权表已够用，再加角色会多一份成员关系。
- **虚拟滚动**：单页上限 100，keyset 已解决深分页。
- **微服务拆分**：当前单服务 + BFF 足够。
- **自研审批流引擎**：先跑通简单审批。

> 文档站：暂不做。后续计划放在 **5174 管理台内，仅管理员可访问**（不是独立站点）。

---

## 19. 多服务器架构评估

### 当前架构

- 分层：`config` / `capability` / `security` / `control` / `audit` / `module` / `service` / `web`。
- 三个数据源：
  1. `ServerRoutingDataSource`（@Primary）：每台 IBM i 一个连接池，按 `{serverId}` 路由；
  2. `controlDataSource`：菜单、授权、申请、client、服务器注册表、通知、纪元、幂等、偏好、MFA、运行时设置；
  3. `auditDataSource`：审计日志。
- 没有 interface/impl 成对拆分；只在多实现处抽接口：`IbmAuthenticator`、`GroupResolver`、`AttachmentStorage`。
- 控制面 = `JdbcTemplate`；业务面 = MyBatis-Plus（订单已试点 XML）；审计面 = `JdbcTemplate`。

### 多服务器现状

已具备：
- Mapper 全局共用，服务器差异在 DataSource 层；
- 每台服务器独立 host / 账号 / 连接池 / 能力；
- IBM i 用户组按服务器解析；
- 审计带 `SERVER_ID`；元数据缓存按“服务器 + 库”；
- 权限在登录时写入 JWT，业务请求不再查控制库。

待优化或待决策：

| # | 问题 | 影响 | 建议 |
|---|---|---|---|
| 1 | `app.tables.*` 为全局单值 | 四台服务器库名不同时无法区分 | 改为 per-server 表映射 |
| 2 | `ACCESS_GRANT` 无 `SERVER_ID` | 同一用户对四台服务器权限必须相同 | 先确认是否需要按服务器授权 |
| 3 | 连接池只在启动时创建 | 改服务器配置需重启 | 增加受控 reload |
| 4 | `MENU` 全局 | 服务器菜单不同只能靠 capability 过滤 | 一般够用 |
| 5 | 控制库单库 | 单点 | 集中管理 + 备份 |
| 6 | 控制面 SQL 较多 | 易散落 | 复杂 SQL 逐批迁入 XML |

### 运行时设置（APP_SETTING）

- 表：`APP_SETTING`（V7 迁移），列为 `SETTING_KEY`（主键）、`SETTING_VALUE`、`VALUE_TYPE`、`DESCRIPTION`、`UPDATED_BY`、`UPDATED_AT`。
- 种子值与 `application.yml` 默认一致；控制库中的行覆盖 yml，删除行即回到 yml/Properties 默认值。
- `SettingService` 缓存全部行 30 秒，`invalidate()` 立即失效；控制库不可用、键不存在或值解析失败时回退调用方传入的默认值（解析失败记 WARN）。
- 类型化读取：`getInt` / `getLong` / `getBoolean` / `getDouble` / `getString` / `getDuration`（ISO-8601 或 `500ms`、`30s`、`5m`、`2h`、`1d`）。
- 接入点：限流（`rate-limit.requests-per-minute`）、申请冷却（`access.reject-cooldown-days`）、简化告警窗口/阈值/最小请求数/去重（`monitoring.simple-alerts.*`）、慢查询（`query.slow-threshold-ms`）、jt400 慢调用（`jt400.slow-threshold-ms`）、审计保留（`audit.retention-days`，0 仍表示不清理）、高权限目标重置（`admin.allow-privileged-target-reset`）。
- 管理接口：`GET/PUT/DELETE /api/v1/admin/settings[/{key}]`，仅 `ibmi.admin`；写入校验 `VALUE_TYPE` 并审计旧值/新值，未知 key 的 DELETE 返回 404 `RESOURCE_NOT_FOUND`。

### Mapper 与 XML 结论

- Mapper 不按服务器区分：一个业务一套 mapper，服务器由路由数据源决定。
- 四台都有同一业务时写一份共用；结构差异优先用视图/存储过程收敛，必要时按 statement 拆分而不是复制 mapper。
- 未使用 XML 的部分由 MyBatis-Plus（BaseMapper / QueryWrapper）或 `JdbcTemplate` 生成/书写参数化 SQL，表名由动态拦截器统一替换。
- 订单已试点 XML：`mapper/OrdersMapper.xml` 使用逻辑表名 `ORDERS`，支持 OFFSET 分页与 keyset 游标。

### 逻辑表名与映射（设计说明）

**目的**：同一份 SQL 服务多台服务器，物理表位置由配置决定。

**做法**：XML 与实体里写逻辑名（`ORDERS`），由 `DynamicTableNameInnerInterceptor` 在运行时替换为 `app.servers.<id>.tables.*`（找不到时回退全局 `app.tables.*`）。

```yaml
app:
  servers:
    US400CND: { tables: { orders: ORDERLIB.ORDERS, customers: CUSTLIB.CUSTOMERS } }
    US400HKD: { tables: { orders: HKORDERLIB.ORDERS } }
```

**好处**：
- 一份 SQL 适配所有服务器，无需复制 XML；
- 库名变化只改配置，不用重新构建；
- MyBatis-Plus 自动 CRUD 与手写 XML 共享同一映射；
- 测试（H2 schema）与生产（Db2 库）代码一致；
- 多表 JOIN / 聚合视图同样适用，只要每个逻辑表都登记。

**限制**：
- 每个用到的逻辑表都要有映射，漏配会回退全局值；
- 只改“表标识符”，不改存储过程/函数名（`CALL MYPROC` 不受控）；
- 依赖 JSqlParser 解析 SQL，有轻微运行时开销；
- 阅读 XML 时看不到真实表名，需要查配置或看重写后的日志 SQL；
- SQL 结构本身因服务器不同（而非表名不同）时，仍需按 statement 拆分。

**何时直接写全名**：
- 系统表（`QSYS2.*`、`SYSIBM.*`）不登记，拦截器原样保留；
- 固定库的一次性报表查询；
- 所有服务器库名相同：只配全局默认即可，per-server 只是覆盖。

**命名约定**：逻辑名用小写中划线（`orders`、`order-history`），实体 `@TableName` 用大写逻辑名（`ORDERS`），映射值为 `LIB.TABLE`。

### jt400 连接管理

- 已统一：`ibmi/IbmConnectionFactory` 提供
  - `open(serverId)`：使用服务器注册表中的服务账号；
  - `openAs(serverId, user, password)`：用户本人或 `*SECADM` 重置账号的一次性连接。
  IFS 附件、用户组解析、密码验证/重置都改用它，凭证来自注册表/环境变量，不硬编码。
- 本轮优化（全部完成）：

| 项 | 状态 | 实现 |
|---|---|---|
| 远程连接 SSL | ✅ 完成 | `app.servers.<id>.secure=true`：JDBC URL 自动追加 `secure=true`（已有 `secure=` 时不重复），jt400 连接改用 `SecureAS400`（jt400 21 的 `AS400` 没有 `setSecure`）。 |
| 密码缓存 | ✅ 完成 | 每个新建的 AS400/SecureAS400 都调用 `setUsePasswordCache(false)`，密码不再留在 JVM 静态缓存。 |
| Hikari 参数 | ✅ 完成 | 按服务器可配：`connection-timeout-ms`（10000）、`idle-timeout-ms`（600000）、`max-lifetime-ms`（1800000）、`leak-detection-threshold-ms`（0 = 关闭）；mock 与真实服务器都生效。 |
| jt400 调用可观测性 | ✅ 完成 | `ibmi/Jt400Call` 记录耗时；超过 `app.jt400.slow-threshold-ms`（默认 1000）输出 `SLOW JT400 operation=... server=... durationMs=...`；失败只记操作名、耗时和异常类型，不含密码或参数。已用于认证、组解析、IFS 附件。 |
| 命令/程序白名单 | ✅ 完成（执行接口未暴露） | 控制库表 `COMMAND_WHITELIST` / `PROGRAM_WHITELIST`（V6 迁移）优先，空表或不可用时回退 `app.commands.allowed` / `app.programs.allowed`；结果缓存 30 秒，管理端变更后立即失效。管理接口 `/api/v1/admin/jt400/{commands,programs}` 仅 `ibmi.admin`，写操作全部审计。`Jt400CommandService` / `Jt400ProgramService` 先过白名单（否则 `FORBIDDEN`），执行后 `disconnectAllServices()`，审计只记命令名/程序名；没有对外执行接口。 |

- SSL 前置条件（远程三台启用时）：
  - IBM i 侧：在 DCM 中导入或签发应用证书，并把对应 CA 证书分发给客户端；
  - 客户端：把 IBM i 证书或其 CA 导入 JVM truststore（或让 `javax.net.ssl.trustStore` 指向专用 truststore）；
  - JDBC URL 的 `secure=true` 与 jt400 的 `SecureAS400` 由同一个 `app.servers.<id>.secure` 开关控制。

- 命令/程序白名单（执行接口未暴露）：
  - 控制库表：`COMMAND_WHITELIST` / `PROGRAM_WHITELIST`（V6），只使用 `ENABLED = 'Y'` 的行；
  - 回退：控制库为空或不可用时使用 `app.commands.allowed` / `app.programs.allowed`；
  - 缓存：30 秒，管理端新增/删除后主动失效；
  - 管理：`GET/POST/DELETE /api/v1/admin/jt400/commands` 与 `/programs`，仅 `ibmi.admin`；
  - 执行：`Jt400CommandService` / `Jt400ProgramService`，仅供内部调用，没有 Controller。



### 建议顺序

1. 确认第 2 点（权限是否按服务器区分）→ 决定控制库结构；
2. per-server 表映射（第 1 点）；
3. 动态连接池 reload（第 3 点）。

---

## 附录 A：初始 pom 依赖清单（Boot 2.7 / Java 11）

```xml
<parent>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-parent</artifactId>
  <version>2.7.18</version>
</parent>

<properties>
  <java.version>11</java.version>
</properties>

<dependencies>
  <!-- Web / JSON -->
  <dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-web</artifactId>
  </dependency>

  <!-- 参数校验 -->
  <dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-validation</artifactId>
  </dependency>

  <!-- 安全 + JWT（自建签发需要 jose / resource server） -->
  <dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-security</artifactId>
  </dependency>
  <dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-oauth2-resource-server</artifactId>
  </dependency>

  <!-- 数据访问（MyBatis-Plus 会传递引入 jdbc） -->
  <dependency>
    <groupId>com.baomidou</groupId>
    <artifactId>mybatis-plus-boot-starter</artifactId>
    <version>3.5.x 最新版</version>
  </dependency>

  <!-- IBM i 驱动 -->
  <dependency>
    <groupId>net.sf.jt400</groupId>
    <artifactId>jt400</artifactId>
    <version>Maven Central 最新版</version>
  </dependency>

  <!-- 监控 -->
  <dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-actuator</artifactId>
  </dependency>

  <!-- OpenAPI（Boot 2 用 1.x） -->
  <dependency>
    <groupId>org.springdoc</groupId>
    <artifactId>springdoc-openapi-ui</artifactId>
    <version>1.8.0</version>
  </dependency>

  <!-- 测试 -->
  <dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-test</artifactId>
    <scope>test</scope>
  </dependency>
  <dependency>
    <groupId>org.springframework.security</groupId>
    <artifactId>spring-security-test</artifactId>
    <scope>test</scope>
  </dependency>
</dependencies>
```

版本约定：

- `jt400`、`mybatis-plus` 用 Maven Central 上的最新 3.5.x / 最新版，并记录到变更日志。
- 升级 Boot 3 时：MyBatis-Plus 换 `mybatis-plus-spring-boot3-starter`，springdoc 换 2.x。
- 不用 JPA / Hibernate。
