# 分析报告（更新版）

> 日期：2026-12-14
> 范围：`ibmirestapi/api`、`ibmirestapi/web`（管理台）、`ibmiportal/portal-backend`、`ibmiportal/portal-frontend`（用户门户）
> 方式：静态阅读主要源码 + 构建 + 自动化测试 + 本地启动实测
> 说明：`ibmiops` 按决定不上线，本报告不再分析。上一版中“控制表落在第一台业务服务器库”的结论已更正，见第 1 节。

## 1. 本轮更正与已确认事项

| 事项 | 结论 |
|---|---|
| 控制表位置 | **更正**：控制表实际落在审计库（`app.audit.jdbc-url`），不是第一台业务服务器的库。已用文件库实测确认。 |
| 管理台管理员名单 | 按当前决定，管理台只对运维开放，暂不作为风险项。后续可在后台加管理员名单，作为加固项。 |
| 门户改密允许留空当前密码 | 有意设计（管理员不知道用户当前密码），不再列为问题。 |
| `ibmiops` | 不上线，不分析。 |

## 2. 验证结果

| 检查 | 结果 |
|---|---|
| `api` `mvn -DskipTests package` | 通过 |
| `api` `mvn test` | 50 个用例全部通过 |
| `portal-backend` `mvn test` | 10 个用例全部通过 |
| `web` `npm run build` | 通过，主包 1,196 kB（gzip 389 kB），有 >500 kB 警告 |
| `portal-frontend` `npm run build` | 通过，主包 1,333 kB（gzip 425 kB），有 >500 kB 警告 |
| 运行日志 | API、门户后端、门户前端的错误日志均为空 |

控制表位置实测：把两台 mock 服务器和审计库分别指向三个临时文件库，启动 API 后检查：

```
US400CND 库 : 0 张表
US400HKD 库 : 0 张表
审计库      : 13 张表（IBMI_SERVER、MENU、ACCESS_GRANT、AUDIT_LOG ...），MENU 有 6 行种子数据
```

Spring 的自动配置报告给出了原因：

```
JdbcTemplateAutoConfiguration.JdbcTemplateConfiguration:
  Did not match:
    - @ConditionalOnSingleCandidate (types: JdbcTemplate) found a single bean 'auditJdbcTemplate'
    - @ConditionalOnMissingBean (types: JdbcOperations) found beans of type 'JdbcOperations' auditJdbcTemplate
```

即：`AuditDataSourceConfig` 先注册了 `auditJdbcTemplate`，Spring Boot 不再创建默认 `JdbcTemplate`；所有控制面服务按类型注入，只能拿到它。

## 3. 架构现状

```
浏览器（管理台 web）
  └─ /api  → ibmirestapi:8080
       ├─ 业务数据源：ServerRoutingDataSource（按 {serverId} 路由到各服务器连接池）
       ├─ 审计数据源：auditDataSource（AUDIT_LOG）
       └─ 控制面：目前复用 auditJdbcTemplate
            ├─ IBMI_SERVER / API_CLIENT / MENU / ACCESS_GRANT
            ├─ ACCESS_REQUEST / ACCESS_APPROVER / NOTIFICATION
            └─ LOGIN_ATTEMPT

浏览器（用户门户 portal-frontend）
  └─ /portal → portal-backend:8082（httpOnly Cookie 保存用户 JWT）
       └─ 转发 /api/v1/** → ibmirestapi:8080
```

关键事实：

- 业务数据源是 `@Primary`，但控制面没有用它。
- 控制面没有独立配置项；`docs/ADMIN_CONSOLE.md` 写的 `app.control.jdbc-url` 在代码里不存在。
- 门户后端不持有 IBM i 凭据，只转发用户 JWT；Cookie 为 httpOnly。
- 门户后端有连接/读取超时（5s / 30s），这一点比 `ibmiops` 做得好。

## 4. 问题清单（按价值排序）

### 4.1 生产配置仍是开发态（高）

证据：`api/src/main/resources/application.yml`

- `app.auth.mock: true`，mock 账号包含 `ADMIN / 123`、`QSECOFR / qsecofr-pass`。
- 四台服务器全部 `mock: true`，使用 H2 内存库。
- client secret 默认 `change-me-iops / change-me-ai / change-me-cnd`（明文）。
- `app.security.jwt.rsa-private-key / rsa-public-key` 为空，每次重启重新生成密钥。
- `app.security.strict: false`，启动只打警告。
- `app.audit.jdbc-url` 默认 H2 内存库。

影响：默认 jar 直接部署即可用弱口令登录；重启后所有 token 失效；审计数据重启即丢。

建议：拆 `application-dev.yml` / `application-prod.yml`；生产强制 `strict: true`、删除 mock 账号、关闭 mock 服务器、固定 RSA 密钥、审计指向持久库；在 `DEPLOYMENT.md` 增加“生产必改清单”。

工作量：1–2 天。

### 4.2 菜单授权只在界面生效（高）

现状：系统有两套权限。

- token scope：`ibmi.read`、`orders.read/write`、`customers.read`、`calendar.read/write`，由每个接口的 `@PreAuthorize` 检查。
- 菜单授权：`ACCESS_GRANT` 的 USE / VIEW / NONE，只被 `MenuService.menusFor()` 和 `AccessRequestService` 读取。

数据接口不查菜单授权。`ServerInterceptor` 只检查服务器 ACL 和模块能力。

影响：管理员把 `orders.list` 设为 NONE 后，门户隐藏菜单，但用户仍可直接请求 `/portal/servers/{id}/orders` 拿到数据。菜单授权目前是界面约定，不是服务端约束。

建表不等于生效：`C1__control.sql` 已包含 `ACCESS_GRANT`，`ControlSchemaService` 启动时也会建表；缺的是接口层的检查。

建议（二选一）：

- 方案 A：登录时按 `effectiveLevels(user)` 决定发哪些 scope。只改 `UserAuthService.login`，所有接口自动生效；授权变更后需重新登录（token 30 分钟）。
- 方案 B：在 `ServerInterceptor` 里按请求路径匹配 `MENU.PATH`，等级小于 2 就拒绝。立即生效，但每次请求要查控制库，需要缓存。

推荐 A，必要时再加 B 的缓存版本。需要先定：`aclConfigured()` 为 false（没有任何授权）时保持“全部可用”，否则新环境上线后所有人无权限。

工作量：2–3 天（主要是菜单 key 与接口路径的映射和测试）。

### 4.3 控制面寄生在审计库（中高）

现状：控制表（服务器注册表、client、菜单、授权、审批、通知、限流）实际由 `auditJdbcTemplate` 读写，位置由 `app.audit.jdbc-url` 决定。

影响：

- 改审计地址，控制数据跟着“搬走”；停用审计，控制面一起悬空。
- 审计清理如果按库操作，容易误伤控制表；控制数据增长也影响审计库的备份与保留。
- 文档里的 `app.control.jdbc-url` 不存在，运维无法从配置判断平台数据存在哪。
- `ControlSchemaService` 执行不带库名的 `CREATE TABLE`，表会建在连接的默认库，不一定是目标库（例如 `LIBAAA`）。需要在 JDBC URL 里设置 `currentSchema`，或确认连接用户的默认库。
- 建表失败只打 warning，不阻止启动；DDL 权限不足时应用能起来，但管理台页面会报错。

按当前部署（API 部署在 US400CND，控制库和审计库都在 US400CND 的 `LIBAAA`），物理位置可以接受。问题在隐式绑定和 schema 不确定，不在“放在哪台机器”。

建议（不必立刻拆库）：

1. 新增 `app.control.*` 配置和独立的 `controlJdbcTemplate`，默认指向 `LIBAAA`；审计保持独立配置。
2. 两者可以先指向同一个库，以后再拆。
3. JDBC URL 明确 `currentSchema=LIBAAA`。
4. 上线前确认连接账号在该库有建表权限。
5. 文档与配置对齐；`C1__control.sql` 里的 `AUDIT_LOG` 段可以删除，避免重复。

工作量：阶段一（显式化）半天到 1 天；阶段二（拆库）半天加一次停机窗口。

### 4.4 门户会话防御不足（中）

证据：

- `portal.cookie.secure` 默认 `false`。
- Cookie 为 `SameSite=Lax`，没有 CSRF token。
- 门户后端没有 Spring Security，响应没有 `X-Frame-Options`、`X-Content-Type-Options` 等安全头。
- 没有服务端会话吊销；退出只清 Cookie，已签发的 JWT 仍有效到过期。
- 会话固定 30 分钟，没有续期。

影响：SameSite=Lax 挡住了大部分跨站请求，但点击劫持、同站子域攻击、Cookie 被复制后的重放仍有余地。

建议：生产强制 `secure=true`；加 CSRF token 或 Origin 校验；加安全响应头；退出时记录吊销（或缩短 TTL）；评估滑动续期。

工作量：1 天。

### 4.5 订单写入与导入健壮性（中）

证据：`OrdersController`、`OrdersExcelService`

- `PUT /orders/{id}` 不校验 `status` 取值，`amount` / `customerId` 非法值会变成 500。
- 先读后写，没有版本号或乐观锁，并发更新会互相覆盖。
- Excel 导入忽略文件里的 `CREATED_AT`，一律写当前时间；没有行数上限；失败行只计数不回传原因；部分成功也返回 200。
- 导出没有行数上限，大表会一次性进内存。
- Spring 默认上传上限 1 MB，真实订单表容易超过，用户会看到“文件过大”。

建议：状态枚举校验、金额/客户号校验、乐观锁、导入行数上限与逐行错误、导出上限、显式配置上传大小。

工作量：2–3 天。

### 4.6 查询正确性与错误信息（中）

证据：`GenericQueryService`

- 每个请求 `new JdbcTemplate(dataSource)`，应注入单例。
- 没有 `ORDER BY`，翻页行序不稳定，可能重复或漏行。
- `page * size` 用 `int`，超大页码可能溢出为负 offset。
- 每页执行一次 `COUNT(*)`，深分页慢。
- 查询失败时把 IBM i 的原始错误消息返回给调用方。

建议：注入单例、默认按主键排序（或白名单排序列）、分页参数改 `long`、错误信息只返回错误码 + traceId，详细原因进日志。

工作量：2 天。

### 4.7 审计可运维性（中）

证据：`AuditService`

- 默认 H2 内存库，重启即丢。
- 没有保留/清理策略，长期运行会无限增长。
- 列表 `SELECT *` + `COUNT(*)`。
- 导出上限 10000 行，但不提示被截断。

建议：生产指向持久库；加保留天数清理作业；列表只查需要的列；导出返回“是否截断”和总数。

工作量：1 天。

### 4.8 Swagger 与 CORS（中）

- `SecurityConfig` 把 `/v3/api-docs/**`、`/swagger-ui/**` 放进 `permitAll`，生产会暴露完整接口清单。
- API 没有 CORS 配置（`WebConfig` 只注册拦截器）。开发靠 Vite 代理没问题，生产若前后端不同源会失败。

建议：按 profile 关闭 Swagger 或加管理员权限；补可配置的 CORS，或明确要求同源部署并写进部署文档。

工作量：半天。

### 4.9 前端体积与复用（低到中）

- 管理台主包 1,196 kB，门户主包 1,333 kB，均有构建警告。
- Element Plus 全量引入。
- 管理台与门户各自实现布局、主题、TagsView、PageHeader、i18n 门禁脚本。
- 门户 `e2e/login.spec.js` 没有对应依赖和 npm 脚本，实际跑不起来。
- 门户订单页的编辑/删除按钮不按 `orders.write` 隐藏，无权限用户点击后才收到 403。

建议：按需引入 Element Plus、拆 chunk；抽公共组件；按 scope 控制写操作按钮；补 e2e 依赖或删除脚本。

工作量：2–3 天。

### 4.10 框架版本（长期）

Spring Boot 2.7 已停止社区维护，项目按 Java 11 编译。升级到 Boot 3 + Java 17 需要确认 IBM i 上的 JVM 与 jt400 版本。不升级则至少固定依赖版本并订阅商业支持。

## 5. 前后端优化清单

### API（ibmirestapi/api）

1. 生产 profile：删 mock 账号、`strict=true`、固定 RSA 密钥、持久审计库。
2. 菜单授权在接口层生效（方案 A 优先）。
3. 显式控制数据源 + `currentSchema` + 建表权限检查。
4. 订单写入校验、乐观锁、导入/导出上限、上传大小。
5. 查询注入单例、默认排序、`long` 分页、错误信息脱敏。
6. 审计保留策略与导出截断提示。
7. 按 profile 关闭 Swagger；补 CORS。
8. JWT audience 判空（`jwt.getAudience()` 可能为 null）。
9. 评估 Boot 3 / Java 17。

### 管理台（ibmirestapi/web）

1. 按需引入 Element Plus，配置 chunk 拆分。
2. 抽 `StatusTag`、`TimeText`、`EmptyState`、`AppPagination`。
3. 统一表格数值列右对齐与时间格式。
4. 与门户抽共享包，消除布局/主题/http 双份实现。
5. 后续加管理员名单校验（按当前决定，暂不做）。

### 门户后端（ibmiportal/portal-backend）

1. 生产强制 `secure=true`，加 CSRF/Origin 校验和安全响应头。
2. 退出与会话吊销策略。
3. 上传大小配置与错误映射。
4. 菜单授权检查（与 API 方案配套）。
5. 补 `/actuator/health` 便于探活。

### 门户前端（ibmiportal/portal-frontend）

1. 按需引入 Element Plus，拆 chunk。
2. 按 scope 控制写操作按钮。
3. 统一分页/表格/空态组件。
4. 补 e2e 依赖或删除不可运行的脚本。
5. 会话过期提示与自动回登录页（已有 401 处理，可加倒计时）。

## 6. 建议顺序

| 阶段 | 内容 |
|---|---|
| 上线前必须 | 4.1 生产配置、4.2 菜单授权、4.3 控制数据源显式化、4.8 Swagger/CORS |
| 上线前建议 | 4.4 门户会话、4.5 订单健壮性、4.7 审计持久化 |
| 上线后第一轮 | 4.6 查询与错误信息、4.9 前端优化 |
| 长期 | 4.10 框架升级、共享包 |

## 7. 没有验证的部分

- 没有连接真实 IBM i：jt400 连接、`QSYCHGPW` 改密、PASE 上的 Java 11 运行、Db2 for i 上的建表与 `currentSchema` 都未实测。
- 没有启动浏览器逐页点击，页面视觉与交互未人工确认。
- 没有压测：分页、Excel 导入导出、审计查询的实际性能未测量。
- 没有检查生产环境变量与密钥管理现状。

## 8. 处理进展（2026-12-14 更新）

| 项 | 状态 | 说明 |
|---|---|---|
| 4.1 生产配置仍是开发态 | ✅ 已修 | 新增 `application-prod.yml`：`strict=true`、`mock=false`、RSA/控制库/审计库来自环境变量、Swagger 默认关闭。`SecurityStartupValidator` 在 strict 下同时检查 mock 鉴权、mock 服务器、H2 审计/控制库，不安全则拒绝启动。清单见 `docs/PRODUCTION_CHECKLIST.md` |
| 4.2 菜单授权只在界面生效 | ✅ 已修 | 登录时按 `MenuService.levelsFor(serverId,user)` 决定 scope：菜单 level=2 才授予 orders/customers/calendar 权限；ACL 未配置时保持全部可用。权限变更后重新登录即生效。新增测试 `loginScopesFollowMenuLevels` |
| 4.3 控制面寄生在审计库 | ✅ 已修（显式化） | 新增 `app.control.*` 与 `controlJdbcTemplate`；开发默认仍指向同一 H2，生产可分别配置。控制库 URL 应设置 `currentSchema`。`C1__control.sql` 已移除重复的 `AUDIT_LOG` |
| 4.4 门户会话防御 | ✅ 已修 | Origin/Referer 校验、安全响应头、登出 jti 吊销；`secure` Cookie 生产必须开启；滑动续期未做。测试 18 个 |
| 4.5 订单写入/导入健壮性 | ✅ 已修 | 状态/金额/客户号校验、乐观锁、导入 5000 行上限与逐行错误、导出 10000 行截断、上传 10MB。报告中“非法 amount 返回 500”不准确，实际是 400 |
| 4.6 查询正确性与错误信息 | ✅ 已修 | 单例 JdbcTemplate、可选 sort（白名单）、long offset、分页上限、错误信息脱敏 |
| 4.7 审计可运维性 | ✅ 已修 | 显式列查询、导出截断响应头、保留天数 + 定时清理 |
| 4.8 Swagger 与 CORS | ✅ 已修 | Swagger 由 `SWAGGER_ENABLED` 控制（prod 默认 false）；新增 `app.cors.allowed-origins` 与 `CorsConfigurationSource`，`SecurityConfig` 启用 `cors()` |
| 4.9 前端体积与复用 | ⚠️ 部分 | 已按 `orders.write` 隐藏写按钮、清理不可运行的 e2e；Element Plus 按需引入、共享组件包未做（需单独一轮） |
| 4.10 框架版本 | ⏸ 暂缓 | 受 IBM i 上的 Java 版本限制，暂不升级 Boot 3 / Java 17，保持 Boot 2.7 + Java 11 |
| JWT audience 判空 | ✅ 已修 | audience 为空时返回 401，不再 NPE/500 |

当前测试数：API **68** 个、门户后端 **18** 个用例全部通过。
