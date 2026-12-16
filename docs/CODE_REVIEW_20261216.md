# 全项目 Code Review（2026-12-16）

> 范围：`ibmirestapi/api`、`ibmirestapi/web`、`ibmirestapi/mcp`、`ibmiportal/portal-backend`、`ibmiportal/portal-frontend`
> 方式：静态审查 + 全量测试 + Checkstyle + 前端门禁

## 1. 验证结果

| 项目 | 结果 |
|---|---|
| API `mvn -B clean test` | **161 passed** |
| API `mvn -B checkstyle:check` | **0 violations** |
| portal-backend `mvn -B test` | 35 passed |
| MCP `npm test` | 19 passed |
| web `typecheck / check / test / build / lint` | 全通过（103 个测试） |
| portal `typecheck / check / test / build / lint` | 全通过（78 个测试） |

## 2. 确认良好的部分

- 权限单一来源：`ACCESS_GRANT` → 登录 `permissions`/`perms` → `@perm.can(...)`；前端 `v-permission` 只做展示控制。
- 后端兜底：`PermissionChecker` 的查找顺序（当前服务器 → `auth_server` → 旧 `permissions`）合理。
- 未配置 ACL 时写权限仍受 `write-groups` 限制。
- `V5` 迁移用空字符串而不是 `NULL` 表示“全局”，正确规避了唯一索引对 NULL 的行为差异。
- `ServerPoolManager` 重建失败时保留旧连接池（先发布新池再关闭旧池）。
- 前端无 `console.log`、`debugger`、`@ts-ignore`、`v-html`、硬编码颜色；定时器全部走 `useInterval/useTimeout`。

## 3. 发现的问题

| ID | 级别 | 位置 | 问题 | 建议 |
|---|---|---|---|---|
| CR-01 | 中 | `config/ServerPoolManager.reload` | 新池发布后**立即** `old.close()`。在途请求仍持有旧池连接，Hikari 关闭时会放弃这些连接，可能在请求中途出现连接关闭错误。 | 延迟关闭（如优雅排空或延迟 N 秒），或记录风险并接受。 |
| CR-02 | 中 | `security/UserAuthService.permissionsByServer` | 登录时为**每台服务器**调用 `menuService.levelsFor` 和 `groupsOf`；生产环境 `Jt400GroupResolver` 可能为每台服务器建立一次 IBM i 连接，登录变慢。 | 在单次登录内缓存组解析结果；或只对 `servers` claim 中的服务器计算。 |
| CR-03 | 中 | `perms` claim | 权限按服务器展开后 JWT 明显变大（4 台 × 十余项权限），且 `servers` claim 改为全部服务器。 | 评估只写非空服务器、或压缩 claim；注意 IBM i 上的 token 大小。 |
| CR-04 | 低 | `V5__access_grant_server_id.sql` | 使用 `DROP TABLE IF EXISTS` 与固定索引名 `IDX_ACCESS_GRANT_SUBJECT`，在 Db2 for i 上需确认语法支持且索引名不冲突。 | 真实 IBM i 验证；必要时改为先查系统目录。 |
| CR-05 | 低 | `ServerPoolManager.createPool`（mock） | 对 mock 服务器 reload 会重跑 mock 脚本（DROP SCHEMA + 重建），清空内存数据；若同时有请求，可能互相影响。 | 仅开发环境行为，写入部署/README 说明。 |
| CR-06 | 低 | `config/TableNameResolver.lookup` | 每次请求线性遍历映射（可忽略）。 | 可在绑定时统一转大写 key。 |
| CR-07 | 信息 | `control/ControlDao` | 只收敛了高频查询，复杂查询仍在 service。 | 后续按需迁 XML。 |
| CR-08 | 信息 | 前端 | 部分页面文件仍偏大（PortalLayout 817、AdminLayout 790、AccessView 704 行）；覆盖率约 60%。 | 按需再拆、逐步提高覆盖率。 |

## 4. 建议

1. **CR-01**：优先处理，属运行时稳定性问题。
2. **CR-02**：登录性能，真实 IBM i 上验证后再定。
3. **CR-03**：与 CR-02 一起评估（减少服务器或压缩 claim）。
4. CR-04：列入 IBM i 上线验证清单。

## 5. 结论

功能逻辑自洽，安全边界清晰，测试与静态检查全部通过。没有高危问题；中等问题集中在**动态连接池的关闭时机**和**登录时的多服务器权限计算成本**，建议上线前处理 CR-01，CR-02/CR-03 在真实环境压测后决定。

## 6. 修复记录（同日）

| ID | 状态 | 修复 |
|---|---|---|
| CR-01 | ✅ 已修 | `ServerPoolManager` 改为在后台线程等待旧池活动连接归零（最长 60 秒）后再关闭，reload/删除都不再立即关闭 |
| CR-02 | ✅ 已修 | 登录时为每台服务器的组解析加缓存（同一 serverId 只解析一次） |
| CR-03 | ✅ 已修 | `perms` claim 只保存与全局 `permissions` 不同的服务器覆盖项；运行时无覆盖项则回退全局，token 显著变小 |
| CR-04 | ⏳ 待 IBM i 验证 | `DROP TABLE IF EXISTS` 与索引名 |
| CR-05 | 📄 已说明 | mock reload 会重置内存数据，属开发环境行为 |

修复后验证：`mvn -B clean test` → **161 passed**；`mvn -B checkstyle:check` → **0 violations**。

## 7. 第二轮复审（同日，新增改动）

**范围**：`APP_SETTING` 运行时设置、jt400 加固（SSL / 密码缓存 / Hikari 参数 / 调用日志 / 控制库白名单）、`IbmConnectionFactory`、前端 TypeScript strict 完成、门户公共路由。

**验证**：
- `ibmirestapi/api`：`mvn -B clean test` → **206 passed**；`checkstyle:check` → **0 violations**。
- 三个前端：最近一轮 agent 的 typecheck / i18n / test / build / lint 全部通过。
- `portal-backend`：35 个测试通过；MCP：19+ 个测试通过。

**确认良好**：
- `SettingService`：类型化解析、非法值回退并告警、30 秒缓存与主动失效、控制库不可用返回空快照；`0` 值（如审计保留 0 天）不被当作空。
- `CommandWhitelist`：空列表默认拒绝；参数前缀按 token 边界匹配；控制库优先、配置回退。
- `IbmConnectionFactory`：统一 `SecureAS400`（SSL）与 `setUsePasswordCache(false)`，凭证只来自注册表。
- 控制库迁移 V1–V7 与索引、权限纪元、按服务器权限、运行时设置均有测试覆盖。

**发现的问题**：

| ID | 级别 | 位置 | 问题 | 建议 |
|---|---|---|---|---|
| CR2-01 | 低 | `ibmi/CommandWhitelist` | 同一个类既做 `@ConfigurationProperties` 绑定又做执行判定；无参数规则（如 `DLYJOB`）会放行任意参数 | 拆分配置与判定；执行服务拒绝换行/控制字符，并明确参数必须来自服务端常量，不得拼接用户输入 |
| CR2-02 | 低 | `control/SettingService` | 控制库不可用时会缓存空快照 30 秒，库恢复后最多 30 秒仍使用默认值 | 可接受；在文档注明，或在加载失败时缩短 TTL |
| CR2-03 | 低 | `ibmi/IbmConnectionFactory` | 返回未连接的 `AS400`，调用方必须自行 `disconnectAllServices()`（`AS400` 不是 `AutoCloseable`） | 在 Javadoc 写明，或提供 `withConnection(serverId, fn)` 模板方法统一释放 |
| CR2-04 | 信息 | `attachment/IfsAttachmentStorage` | 真实 IFS 目录与权限未在 IBM i 验证 | 列入上线验证清单 |
| CR2-05 | 信息 | web / portal 公共组件 | 两个前端重复实现（既定决策） | 保持“改动时两边同步”的约定 |

**结论**：新增改动没有高危问题；两条低风险项可在后续小轮次处理。

**修复（同日）**：
- CR2-01 ✅ `CommandWhitelist` 拒绝含 NUL/CR/LF 的命令，`Jt400CommandService` 在执行前再做一次单行校验。
- CR2-02 ✅ 控制库不可用时的空快照缓存 TTL 降为 5 秒。
- CR2-03 ✅ `IbmConnectionFactory` 新增 `withConnection(serverId, action)` 模板方法，统一断开 jt400 服务。
- 验证：`mvn -B clean test` → **206 passed**；`mvn -B checkstyle:check` → **0 violations**。
