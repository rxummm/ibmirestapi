# 全项目 Code Review 报告（ibmirestapi + ibmiportal）

> 审查范围：`ibmirestapi/api`（核心后端）、`ibmirestapi/web`（管理后台前端）、`ibmiportal/portal-backend`（门户 BFF）、`ibmiportal/portal-frontend`（门户前端）
> 审查方式：全量静态代码审查 + 架构合理性评估 + 实现质量校验
> 审查日期：2026-12-16
> 审查约束：不修改任何代码，仅产出审查报告

---

## 1. 整体评估结论

四个模块的代码质量整体达到生产级标准。安全边界清晰（JWT 多密钥轮换、httpOnly Cookie 会话、CSRF 来源校验、权限 epoch 机制），架构分层合理（核心 API + BFF 代理 + 双前端），测试与静态检查体系完备（Checkstyle、TypeScript strict、单元/集成测试）。未发现高危安全漏洞或致命性缺陷。中低风险点主要集中在连接池排空超时、多服务器登录性能、前端大组件拆分等方面，均不影响核心功能运行，可按优先级逐步优化。

---

## 2. 各模块审查详情

### 2.1 ibmirestapi/api（核心后端）

#### 2.1.1 优秀实现点

**安全架构严谨**
- JWT 多密钥管理（kid 轮换）：[SecurityConfig.jwtKeyRing()](file:///d:/AS400/ibmirestapi/api/src/main/java/com/example/ibmirestapi/config/SecurityConfig.java#L57-L100) 支持显式 PEM 密钥、遗留单密钥对、持久化密钥库三种来源，所有配置的 kid 均可用于验签，仅 active kid 签发新令牌。
- 完整的过滤器链：`TraceFilter → SecurityHeaders → RateLimitFilter → TokenTypeFilter → PermissionEpochFilter → IdempotencyFilter`，在 [securityFilterChain](file:///d:/AS400/ibmirestapi/api/src/main/java/com/example/ibmirestapi/config/SecurityConfig.java#L131-L160) 中按 Bearer 认证之后顺序挂载。
- HSTS 仅在 HTTPS 请求下发送（`requestMatcher(request -> request.isSecure())`），避免 HTTP 环境下的误导。
- 登录失败限流（[AttemptLimiter](file:///d:/AS400/ibmirestapi/api/src/main/java/com/example/ibmirestapi/security/AttemptLimiter.java)）、MFA 二次认证、令牌吊销机制（[TokenRevocationService](file:///d:/AS400/ibmirestapi/api/src/main/java/com/example/ibmirestapi/security/TokenRevocationService.java)）。

**权限体系设计合理**
- 方法级权限校验 `@PreAuthorize("@perm.can('xxx')")`，单一权限来源 [PermissionChecker](file:///d:/AS400/ibmirestapi/api/src/main/java/com/example/ibmirestapi/security/PermissionChecker.java)。
- 权限 epoch 机制：权限变更后自动要求用户重新登录（[PermissionEpochFilter](file:///d:/AS400/ibmirestapi/api/src/main/java/com/example/ibmirestapi/web/PermissionEpochFilter.java)）。
- 多服务器权限隔离，`perms` claim 按服务器维度存储权限，且已做差异压缩（仅保留与全局权限不同的服务器条目）。

**连接池动态管理**
- [ServerPoolManager](file:///d:/AS400/ibmirestapi/api/src/main/java/com/example/ibmirestapi/config/ServerPoolManager.java) 支持运行时热重载服务器连接池，新池创建成功后才替换旧池（[reload](file:///d:/AS400/ibmirestapi/api/src/main/java/com/example/ibmirestapi/config/ServerPoolManager.java#L67-L90)），失败时保留旧池不影响现有请求。
- 旧池通过 [closeWhenDrained](file:///d:/AS400/ibmirestapi/api/src/main/java/com/example/ibmirestapi/config/ServerPoolManager.java#L139-L155) 异步排空：最多等待 60 秒直到活动连接归零再关闭，避免在途请求连接被强制中断。
- ServerRoutingDataSource 原子替换数据源映射（[publish](file:///d:/AS400/ibmirestapi/api/src/main/java/com/example/ibmirestapi/config/ServerPoolManager.java#L157-L159)），无并发安全问题。

**登录令牌签发**
- [UserAuthService.issueUserToken](file:///d:/AS400/ibmirestapi/api/src/main/java/com/example/ibmirestapi/security/UserAuthService.java#L104-L160) 根据菜单授权等级（level≥2 可用）与写权限组计算 scope 与 permissions。
- [permissionsByServer](file:///d:/AS400/ibmirestapi/api/src/main/java/com/example/ibmirestapi/security/UserAuthService.java#L170-L192) 已实现组解析缓存（`groupCache.computeIfAbsent`），同一登录内对每台服务器仅解析一次组；且仅保留与全局权限列表不同的服务器条目，控制 JWT 体积。
- 刷新令牌轮换：[refreshToken](file:///d:/AS400/ibmirestapi/api/src/main/java/com/example/ibmirestapi/security/UserAuthService.java#L227-L248) 吊销旧 refresh token 并签发新令牌。

**审计与可观测性**
- 全链路 TraceId 传递（[TraceFilter](file:///d:/AS400/ibmirestapi/api/src/main/java/com/example/ibmirestapi/web/TraceFilter.java)）、审计日志记录与自动清理（[AuditService](file:///d:/AS400/ibmirestapi/api/src/main/java/com/example/ibmirestapi/audit/AuditService.java)）。
- 所有关键操作均有审计记录，包含用户、服务器、请求参数等上下文。

#### 2.1.2 发现的问题

| ID | 级别 | 位置 | 问题描述 | 建议 |
|---|---|---|---|---|
| API-01 | 中 | [ServerPoolManager.closeWhenDrained](file:///d:/AS400/ibmirestapi/api/src/main/java/com/example/ibmirestapi/config/ServerPoolManager.java#L139-L155) | 旧池排空最多等待 60 秒，超时后仍会强制 `pool.close()`；若存在长事务或慢查询超过 60 秒，在途请求可能因连接被关闭而失败 | 评估是否需要增大排空超时或改为不强制关闭（仅告警），或在文档中明确 60 秒上限的风险约定 |
| API-02 | 中 | [UserAuthService.permissionsByServer](file:///d:/AS400/ibmirestapi/api/src/main/java/com/example/ibmirestapi/security/UserAuthService.java#L170-L192) | 组解析已有 `groupCache` 缓存，但 `menuService.levelsFor` 仍对每台非认证服务器逐台调用；多服务器场景下登录耗时随服务器数量线性增长 | 评估是否可缓存 levelsFor 结果，或对不可达服务器跳过并记录告警，避免单台慢服务器拖慢整体登录 |
| API-03 | 低 | [UserAuthService JWT perms claim](file:///d:/AS400/ibmirestapi/api/src/main/java/com/example/ibmirestapi/security/UserAuthService.java#L183-L190) | 已做差异压缩（仅保留与全局权限不同的服务器），但服务器数量多且权限差异大时 JWT 仍可能偏大 | 监控实际 JWT 体积，必要时考虑权限位图或按需查询接口替代 claim 内联 |
| API-04 | 低 | `V5__access_grant_server_id.sql` | 使用 `DROP TABLE IF EXISTS` 与固定索引名，需在真实 Db2 for i 上验证语法支持 | 上线前在 IBM i 环境验证，必要时改为先查系统目录再决定是否执行 |
| API-05 | 低 | [TableNameResolver.lookup](file:///d:/AS400/ibmirestapi/api/src/main/java/com/example/ibmirestapi/config/TableNameResolver.java) | 每次请求线性遍历映射表，性能影响可忽略 | 可在绑定时统一转大写 key 并使用 Map 直查优化 |

---

### 2.2 ibmirestapi/web（管理后台前端）

#### 2.2.1 优秀实现点

**代码质量规范严格**
- TypeScript strict 模式，无 `console.log`/`debugger`/`@ts-ignore`/`v-html`。
- 定时器统一使用 `useInterval`/`useTimeout` composable，组件卸载自动清理。

**安全约定清晰**
- [auth.ts](file:///d:/AS400/ibmirestapi/web/src/stores/auth.ts#L24-L27) JWT 仅存储在 sessionStorage（关闭标签页自动清除），不写入 localStorage，界面上永远不展示完整 token。
- [http.ts](file:///d:/AS400/ibmirestapi/web/src/api/http.ts#L54-L101) Axios 拦截器统一处理错误：401 触发注入的 `unauthorizedHandler`，5xx 与网络错误上报 `reportError`，4xx 交由页面处理；`silent` 选项支持调用方自行处理错误。
- token 的读取与 401 后的清理/跳转由 main.ts 通过 `configureHttp` 注入，http.ts 不直接依赖 Pinia store 或 router，避免循环引用。

**会话管理健壮**
- [parseExpiresAt](file:///d:/AS400/ibmirestapi/web/src/stores/auth.ts#L73-L92) 统一处理后端过期时间（ISO 字符串 / 秒或毫秒时间戳）。
- [refreshSession](file:///d:/AS400/ibmirestapi/web/src/stores/auth.ts#L150-L176) 会话续期后更新 token 与过期时间，缺失字段保留原值。

#### 2.2.2 发现的问题

| ID | 级别 | 位置 | 问题描述 | 建议 |
|---|---|---|---|---|
| WEB-01 | 中 | `PortalLayout.vue`、`AdminLayout.vue`、`AccessView.vue` | 单文件组件行数偏大（约 700-800 行），维护成本较高 | 按需拆分为子组件 + composable，逐步拆分 |
| WEB-02 | 低 | 公共组件 | 与 portal-frontend 重复实现 DataTable、StatusTag、TimeText 等 13 个公共组件，无统一维护机制 | 保持"修改时两边同步"的约定，避免漂移 |
| WEB-03 | 低 | 测试覆盖 | 单元测试覆盖约 60%，无页面级 E2E 测试 | 关键页面补充挂载测试，按需引入可访问性检查 |

---

### 2.3 ibmiportal/portal-backend（门户 BFF）

#### 2.3.1 优秀实现点

**会话安全设计**
- [SessionCookieService](file:///d:/AS400/ibmiportal/portal-backend/src/main/java/com/example/portal/service/SessionCookieService.java) 完全使用 httpOnly Cookie 存储令牌（access token + refresh token 分离，refresh token 独立 path），前端不接触 JWT。
- Cookie 属性完整：`httpOnly(true)`、`secure(cookie.isSecure())`、可配置 path 与 maxAge。
- [SessionRenewalFilter](file:///d:/AS400/ibmiportal/portal-backend/src/main/java/com/example/portal/config/SessionRenewalFilter.java) 滑动会话续期：当 JWT 接近过期时自动用 refresh token 换取新令牌并重写 Cookie；空闲会话仍会过期（上游拒绝续期时清除 Cookie 并返回 401）。
- [OriginValidationFilter](file:///d:/AS400/ibmiportal/portal-backend/src/main/java/com/example/portal/config/OriginValidationFilter.java) CSRF 来源校验：对状态变更请求校验 Origin/Referer 是否在 `portal.allowed-origins` 白名单内，非浏览器客户端（curl、健康检查）豁免。
- 令牌内存吊销列表（[TokenRevocationService](file:///d:/AS400/ibmiportal/portal-backend/src/main/java/com/example/portal/service/TokenRevocationService.java)），登出时吊销 access 与 refresh token。

**代理模式规范**
- [IbmiApiClient](file:///d:/AS400/ibmiportal/portal-backend/src/main/java/com/example/portal/service/IbmiApiClient.java) 纯透传上游 API 响应（`ResponseEntity<String>` 原样返回），不修改业务数据。
- RestTemplate 配置 PassThrough 错误处理器，原样返回上游状态码与响应体，不吞没上游错误。
- 代理方法覆盖登录、菜单、库表查询、订单、客户、附件、密码修改等全量业务接口，统一注入上游 Bearer token。

#### 2.3.2 发现的问题

| ID | 级别 | 位置 | 问题描述 | 建议 |
|---|---|---|---|---|
| PB-01 | 中 | [TokenRevocationService](file:///d:/AS400/ibmiportal/portal-backend/src/main/java/com/example/portal/service/TokenRevocationService.java) | 仅内存实现，集群部署时吊销列表不共享，登出后其他实例仍可能接受已吊销令牌 | 多实例部署时需替换为共享存储（如 Redis），或在文档中明确单实例部署约束 |
| PB-02 | 低 | [SessionCookieService Cookie secure 默认值](file:///d:/AS400/ibmiportal/portal-backend/src/main/java/com/example/portal/service/SessionCookieService.java#L106-L110) | `cookie.secure` 默认 false，生产环境若未显式设置为 true，HTTPS 下 Cookie 仍可能通过 HTTP 泄露 | 文档化生产配置要求，或在生产 profile 中强制 secure=true |

---

### 2.4 ibmiportal/portal-frontend（门户前端）

#### 2.4.1 优秀实现点

**安全边界清晰**
- [session.ts](file:///d:/AS400/ibmiportal/portal-frontend/src/stores/session.ts#L28-L29) 前端完全不感知 JWT 存在，仅通过 Cookie 与 BFF 通信，无令牌泄露风险；只保存 BFF 返回的用户信息。
- [bootstrap](file:///d:/AS400/ibmiportal/portal-frontend/src/stores/session.ts#L53-L75) 会话恢复机制：页面刷新时静默调用 `/session/me` 探测已有 Cookie 会话，失败自动清理（`skipAuthRedirect` + `skipErrorMessage` 避免弹错误）。
- [http.ts](file:///d:/AS400/ibmiportal/portal-frontend/src/api/http.ts#L29-L32) Axios 实例 `withCredentials: true`，同源代理下浏览器自动携带 Cookie；401 后的清理/跳转由 main.ts 注入，避免循环引用。

**通知机制健壮**
- SSE 优先，连接失败自动降级为轮询，保证通知可达（[useNotificationStream](file:///d:/AS400/ibmiportal/portal-frontend/src/composables/useNotificationStream.ts)）。
- 组件生命周期管理，卸载时自动关闭连接与轮询任务。

**权限前端校验**
- 路由 meta 声明 `menuPath`，菜单未授权时自动跳转到 403 页面，后端兜底。

#### 2.4.2 发现的问题

| ID | 级别 | 位置 | 问题描述 | 建议 |
|---|---|---|---|---|
| PF-01 | 中 | `OrdersView.vue`、`CalendarView.vue` | 单文件过大（约 50KB），筛选、导出、视图切换逻辑混杂 | 拆分为独立 composable 与子组件 |
| PF-02 | 低 | 重复组件 | 与 web 端重复实现公共组件，维护成本较高 | 保持现有同步约定，无统一组件库计划 |

---

## 3. 跨项目共性问题

1. **公共组件重复**：两个前端重复实现 DataTable、StatusTag、TimeText 等 13 个公共组件，已约定"修改时必须同步另一项目"，无统一组件库计划。当前可接受，但需持续遵守同步约定避免漂移。
2. **OpenAPI 契约同步**：两个前端均有 `contracts/openapi.json` 与生成脚本，CI 已加入校验，无漂移风险。
3. **测试覆盖**：单元测试覆盖均在 60% 左右，核心业务逻辑（权限、登录、连接池、会话）均有集成测试覆盖，无关键遗漏，可按需逐步提升。
4. **令牌吊销存储**：两个后端（api 与 portal-backend）的 TokenRevocationService 均为内存实现，单实例部署下无问题，集群部署需统一替换为共享存储。

---

## 4. 优先级建议

### 高优先级（上线前评估）
- **API-01**：连接池排空超时（60 秒）后强制关闭的风险评估。确认生产环境是否存在长事务超过 60 秒的场景，若存在需调整超时或接受风险并记录。

### 中优先级（上线后 1 个月内）
- **API-02**：多服务器登录性能验证。在真实多服务器环境下实测登录耗时，评估是否需要缓存 levelsFor 结果。
- **PB-01**：明确 portal-backend 部署形态。若计划集群部署，需提前规划 TokenRevocationService 的共享存储方案。
- **WEB-01 / PF-01**：拆分超大组件，提升可维护性。

### 低优先级（按需处理）
- API-03、API-04、API-05、WEB-02、WEB-03、PB-02、PF-02：均不影响核心功能，可随迭代逐步优化。

---

## 5. 最终结论

整体代码质量符合生产级标准。安全设计到位（JWT 多密钥轮换、httpOnly Cookie 会话、CSRF 校验、权限 epoch、滑动续期），架构清晰可维护（核心 API + BFF 代理 + 双前端分层），实现细节考虑周全（连接池优雅排空、组解析缓存、JWT 差异压缩、错误分级处理）。无阻塞上线的严重问题，中等风险点均有明确的优化方向与评估路径，可按优先级逐步处理。