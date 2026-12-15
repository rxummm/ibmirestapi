# iOpsDesk 可参考清单（对照 ibmirestapi / ibmiportal）

日期：2026-12-14
参考项目：`D:\vueprojects\iOpsDesk`（Spring Boot 3.3 + MyBatis-Plus + Vue 3 + Element Plus）

## 0. 先看结论

- **技术栈不同，不要整体照搬**：iOpsDesk 是 MyBatis-Plus + 双 SqlSessionFactory + LPAR 路由数据源 + 自研菜单/审批体系；我们已有 `ServerRoutingDataSource`、`AccessGrantService`、`ACCESS_REQUEST`，架构上不需要换。
- **值得抄的是"工程化零件"**：启动自检、错误码到 HTTP 状态映射、审计切面、IP 级限流、菜单/权限缓存、权限巡检、通知 SSE、前端列表页壳 + 分页 composable + 门禁脚本。
- 下表"价值/工作量"按 高/中/低 给，顺序即建议落地顺序。

## 1. ibmirestapi 后端（api）

| # | iOpsDesk 位置 | 我们现状 | 差异 / 可抄点 | 价值/工作量 |
|---|---|---|---|---|
| B1 | `config/ProductionConfigGuard.java` | `SecurityStartupValidator` 已查 mock 鉴权、mock 服务器、H2 库 | 缺 CORS 仍是 localhost、Cookie/HTTPS、限流口径三项自检；且它用 `InitializingBean`（端口未开就失败），比 `ApplicationRunner` 干净 | 高/低 |
| B2 | `module/audit/annotation/AuditLog.java` + `aspect/AuditLogAspect.java` | `AuditService.record()` 在过滤器/拦截器里手写；`AUDIT_LOG` 无操作者、IP、结果列 | 注解 + 切面统一记录 `traceId/操作者/IP/结果/入参摘要`；管理台"谁撤了授权"才查得出来 | 高/中 |
| B3 | `module/auth/service/LoginRateLimiter.java`、`TrustedProxyMatcher.java` | `AttemptLimiter` 只按 subject（用户名）5 次/5 分钟 | 缺**按 IP** 的维度，挡不住密码喷洒（每个账号试一次）；IHS 反代下还要区分 `remote-addr` / `X-Forwarded-For`，它把两种模式和可信代理名单写得很完整 | 高/中 |
| B4 | `module/auth/service/TokenRevocationService.java` + `JdbcRevokedTokenStore` | `TokenService` 纯无状态 JWT，无 jti 黑名单 | 停用 client / 重置密码后，旧 token 仍可用到过期；照抄"吊销表 + 定时清理"，可选加 token-version | 高/中 |
| B5 | `config/CacheConfig.java` + `AccessEvaluator` 缓存 | `MenuService`/`AccessGrantService` 每请求查库 | 菜单、组、有效权限 Caffeine 缓存 + 变更主动清；管理台改授权后立刻生效要配套 evict | 中/低 |
| B6 | `config/PermissionConsistencyChecker.java` | 只有启动时的配置校验，没有数据巡检 | 启动巡检：`@PreAuthorize` 引用的菜单键是否存在、孤儿授权、审批人缺失/仅 1 人、超 7 天 PENDING；结构错误拒绝启动、运营问题只告警 | 高/中 |
| B7 | `common/GlobalExceptionHandler.java` | `ApiException` 已带 status；其余回 400/500 "Unexpected error" | 可补：`DuplicateKeyException`→409、`NoResourceFoundException`→404、类型不匹配→400，500 文案带 traceId；前端才能按 code 分类 | 中/低 |
| B8 | `common/PageLimits.java` + `PageQuery` | `MAX_PAGE_SIZE=100` 硬编码在 Audit/GenericQuery 两处 | 收口成一个常量 + 统一分页 DTO，避免各接口口径分裂 | 中/低 |
| B9 | `module/notification/service/NotificationStreamService.java` | 通知中心靠前端轮询（`/unread-count`） | SSE 推送未读数；注意 IHS 要关代理缓冲，否则会被攒着不发 | 中/中 |
| B10 | `config/TraceIdFilter.java` | `web/TraceFilter` 已有，但未限制长度/字符 | 加 8–64 位白名单正则，防脏 header 写进日志与响应头 | 低/低 |
| B11 | `deploy/templates/env-vars.cl`、`us400cnd/`、`service-commander.yml` | `api/deploy/ibmi/` 有 start/stop | 环境变量清单、Service Commander 配置、PowerShell 部署脚本可对照补齐 | 中/低 |

不建议抄：双 SqlSessionFactory、`@Version` 乐观锁（我们是 JdbcTemplate 手写 SQL）、`IdBackfillVerifier`（无 MyBatis 自增回填问题）、Excel/PDF 全量导入导出（我们已有 Excel 导出，PDF 无需求）。

## 2. ibmirestapi 前端（web）

| # | iOpsDesk 位置 | 我们现状 | 差异 / 可抄点 | 价值/工作量 |
|---|---|---|---|---|
| F1 | `components/DataTable.vue` | 各页面手写 `el-card + el-table + el-empty + 分页`（如 `AccessView.vue`） | 收口"卡片头 + 列设置 + 工具栏 + 表格 + 分页 + 空状态"；空状态区分无数据/筛选无结果/无权限；`fit` 按视口算高度 | 高/中 |
| F2 | `composables/useTablePage.js` | 各页自己维护 loading/分页/重置 | 统一分页与筛选；`syncQuery` 把筛选写进 URL；**序号丢弃过期响应**（快速改筛选时旧请求不覆盖新数据） | 高/低 |
| F3 | `utils/response.js` | 拦截器直接 `ElMessage.error(后端 message)` | 按错误码/断网/超时/502 给可操作文案；`unwrap`/`unwrapList` 收口信封解包；避免同一次错误弹两次 | 高/低 |
| F4 | `scripts/check-i18n.mjs` + `check-routes.mjs` | 只有 `check-i18n.mjs` | 补路由契约检查：name 唯一、非 PUBLIC 路由必须有 `menuKey` 且两语言包有 `menu.*`、`localeKey` 存在；菜单键写错在构建期就失败 | 高/低 |
| F5 | `composables/`（`useColumnSettings`/`useConfirmDelete`/`useFormDialog`/`useSimpleList`）+ `__tests__` | 无 composable 层，无前端单测 | 删除确认、表单弹窗、列显隐三件套重复度最高；带 Vitest 用例可一起抄 | 中/中 |
| F6 | `components/TableColumnSettings.vue`、`TableActions.vue`、`StatusTag.vue`、`TimeText.vue` | 无 | 小件，配合 F1 使用；`TimeText` 统一时间格式与相对时间 | 中/低 |
| F7 | `utils/virtualWindow.js` | 无，长列表直接渲染 | 审计/授权几千行时窗口化；只有 F1 接入后才需要 | 低/低 |

## 3. ibmiportal 后端（portal-backend）

| # | iOpsDesk 位置 | 我们现状 | 差异 / 可抄点 | 价值/工作量 |
|---|---|---|---|---|
| P1 | `application-ibmi.yml` + `ProductionConfigGuard` | 只有一个 `application.yml`，`portal.cookie.secure=false`、CORS 只放行 localhost:5175 | 加 prod profile + 启动自检：secure 不是 true、CORS 还是 localhost 就**拒绝启动**；这正是报告 4.1 缺的那一半 | 高/低 |
| P2 | `StartupValidator` 的"结构错误拒绝启动 / 运营问题只告警"分级 | 上游不可用才报错 | BFF 可加：上游 base-url 仍指向 localhost、Cookie 名与 API 冲突等在启动期提示 | 中/低 |
| P3 | `TraceIdFilter` 的 header 白名单 | `TraceFilter` 已透传 `X-Request-Id`，清洗较宽松 | 与 API 统一成同一种 header/格式，排障时一条链路能串起来 | 中/低 |
| P4 | `PassThroughResponseErrorHandler` 思路 | 已有同名类 | 保持；仅补 401/403 的文案与状态透传测试 | 低/低 |

不建议抄：JWT 双 token + httpOnly Cookie（门户已是 BFF 会话 Cookie，API 是 Bearer，不要混）、MyBatis、菜单下沉到 LPAR。

## 4. ibmiportal 前端（portal-frontend）

| # | iOpsDesk 位置 | 我们现状 | 差异 / 可抄点 | 价值/工作量 |
|---|---|---|---|---|
| Q1 | `composables/useTablePage.js` | `OrdersView`/`CustomersView`/`QueryView` 各自维护 | 同 F2；门户列表多、重复最明显 | 高/低 |
| Q2 | `utils/response.js` | 拦截器统一弹后端 message；`unwrap.js` 只解信封 | 补断网/超时/502/403 文案映射，避免英文 axios 文案透给最终用户 | 高/低 |
| Q3 | `components/DataTable.vue` 的空状态与 `fit` | 已有 `RecordTable.vue`/`TableDataPanel.vue`（面向任意查询结果），定位不同 | **不要换掉 RecordTable**；只把"筛选无结果 vs 无数据"和固定高度滚动补进去 | 中/低 |
| Q4 | `check-routes.mjs` + Vitest composable 用例 | 只有 `check-i18n.mjs`，`e2e/login.spec.js` 单条 | 路由/菜单键契约检查可直接用；单测优先补 `calendar.js` 这类纯函数 | 中/低 |
| Q5 | `NotificationCenter.vue` + SSE 客户端 | 轮询未读数 | 与 B9 配套时再改前端；不配套就维持轮询 | 低/中 |

## 5. 可直接借的文档与运维件

- `docs/正式环境配置模板-2026-11-30.md`：配置分层 + 环境变量清单，可对照我们 `docs/PLAN_PRODUCTION_CONFIG.md` 补漏。
- `docs/菜单权限与申请审批体系设计.md` §8.3：权限巡检规则，对应 B6。
- `docs/US400CND部署操作手册-2026-12-01.md` + `api/deploy/us400cnd/`：同为 US400CND 单机全栈，目录、环境变量、启停脚本可直接比对。
- `docs/代码评审-三视角-2026-12-13.md`：评审维度模板（项目经理 / Java / IBM i），可复用为下一轮自查清单。
- `web/package.json` 的 `check` 门禁写法（i18n + 路由一起跑，非 0 退出）。

## 6. 建议的落地顺序

1. **P1 + B1**：两个应用的 prod profile 启动自检（含 CORS / Cookie / mock 开关），直接补上报告 4.1。
2. **F3 + Q2 + F4**：前端错误文案与门禁脚本，改动小、立刻减少线上误报。
3. **F2 + Q1 + F1**：先 composable，再逐个列表页换壳，避免一次性大改。
4. **B2 + B3**：审计切面与 IP 限流，安全相关，需要一起补 `AUDIT_LOG` 列。
5. **B6**：权限巡检（先只告警），跑一段时间再决定是否拒绝启动。
6. 其余（B4、B5、B9、F5、F6）按需要排。

## 7. 不要照搬的部分

- MyBatis-Plus、双 SqlSessionFactory、`@Version`、`RoutingDataSource`：我们已有等价实现，换栈只会增加回归面。
- 菜单/权限下沉到每个 LPAR：我们的控制库是集中式的，这是有意选择。
- JWT 双 token + httpOnly Cookie 全站铺开：API 走 Bearer、门户走 BFF Cookie，边界已经清楚。
- wangEditor、ECharts、FastExcel、PDFBox：无对应需求，不引入依赖。
