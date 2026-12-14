# 4.1 生产配置收口：可执行改动计划

> 对应 `docs/ANALYSIS_REPORT_20261214.md` 第 4.1 节。
> 本文只列计划，不改代码。
> 当前工作区已有未提交的 4.1/4.2/4.3/4.8 改动；本计划以这些改动为基础，列出**还差什么**才能安全上线。

## 1. 当前进度

| 项 | 状态 | 证据 |
|---|---|---|
| `application-prod.yml` | 已新增 | `strict=true`、`mock=false`、RSA/控制库/审计库来自环境变量、Swagger 默认关闭 |
| 控制库显式化 | 已新增 | `ControlProperties`、`ControlDataSourceConfig`、`controlJdbcTemplate`；`C1__control.sql` 移除重复 `AUDIT_LOG` |
| 启动检查 | 已扩展 | `SecurityStartupValidator` 检查 mock 鉴权、mock 服务器、H2 审计/控制库 |
| 菜单授权 | 已接入登录 | `UserAuthService` 按 `MenuService.levelsFor` 发 scope |
| CORS / Swagger | 已接入 | `CorsProperties`、`CorsConfigurationSource`、`SWAGGER_ENABLED` |
| 测试 | 通过 | `mvn test` 退出码 0；`SecurityStartupValidatorTest` 4 个用例通过 |
| 上线清单 | 已有初稿 | `docs/PRODUCTION_CHECKLIST.md` |

**关键结论：prod profile 目前还不能直接启动。** 主 `application.yml` 里四台服务器仍是 `mock: true`、三个 client 仍是明文 secret；`application-prod.yml` 没有覆盖这两块。`strict=true` 会让 `SecurityStartupValidator` 拒绝启动。

## 2. 目标状态

| 环境 | 启动方式 | 认证 | 服务器 | 控制/审计库 | 严格检查 |
|---|---|---|---|---|---|
| 生产 | `--spring.profiles.active=prod` | 真实 IBM i | 真实 AS400 | Db2 for i | 开启，缺配置拒绝启动 |
| 开发 | 默认（`mvn spring-boot:run`） | mock | H2 mock | H2 内存 | 关闭 |
| 测试 | `mvn test` | mock | H2 mock | H2 内存 | 关闭 |

原则：

- prod profile 必须自包含：不依赖外部 `application.yml` 也能明确报出缺哪个环境变量。
- 生产不保留任何可用的默认口令、明文 secret、H2 地址。
- 缺 `JWT_RSA_*`、`CONTROL_DB_URL`、`AUDIT_DB_URL`、服务器 `host` 时启动失败。

## 3. 剩余改动清单

### 3.1 `api/src/main/resources/application-prod.yml`（必改）

补三块：服务器、client、启动参数。

```yaml
app:
  auth:
    mock: false
    # 生产默认只读；需要写权限时再填真实 IBM i 组
    write-groups: []

  security:
    strict: true
    # 生产不配置静态 client；上线后在管理台创建，库里只存 BCrypt
    clients: []
    jwt:
      rsa-private-key: ${JWT_RSA_PRIVATE_KEY}
      rsa-public-key: ${JWT_RSA_PUBLIC_KEY}

  servers:
    US400CND:
      description: IBM i US400CND
      default-library: ORDERLIB
      capabilities: [core, orders, calendar]
      allowed-tables: [ORDERLIB.ORDERS]
      mock: false
      host: ${US400CND_HOST}
      # 必须显式覆盖，否则主配置里的 H2 jdbc-url 会保留
      jdbc-url: jdbc:as400://${US400CND_HOST};prompt=false;translate binary=true
      username: ${US400CND_DB_USER}
      password: ${US400CND_DB_PASS}
      pool-size: 3

    US400HKD:
      description: IBM i US400HKD
      default-library: CUSTLIB
      capabilities: [core, customers]
      allowed-tables: [CUSTLIB.CUSTOMERS]
      mock: false
      host: ${US400HKD_HOST}
      jdbc-url: jdbc:as400://${US400HKD_HOST};prompt=false;translate binary=true
      username: ${US400HKD_DB_USER}
      password: ${US400HKD_DB_PASS}
      pool-size: 3

server:
  forward-headers-strategy: framework

logging:
  file:
    name: ${LOG_FILE:/home/ibmiapi/logs/ibmirestapi.log}
```

说明：

- **必须写 `jdbc-url`**。Spring 的 profile 配置对 map 是合并，不是替换；只写 `mock: false` 和 `host`，主配置里的 `jdbc:h2:mem:...` 仍会生效。
- 只保留实际部署的服务器。US400CN / US400HK 不用就从 prod 配置里删掉。
- `capabilities` 和 `allowed-tables` 按真实库表填；写错会导致接口 404 或 `TABLE_NOT_ALLOWED`。
- `app.control` 注释里的示例库名改成实际库（如 `LIBAAA`）。

### 3.2 `SecurityStartupValidator`（必改）

| 改动 | 原因 |
|---|---|
| `clients` 为空时只警告，不阻止启动 | 生产改为管理台创建 client；空列表是正常初始状态 |
| 非 mock 服务器 `host` 为空时记为问题 | `Jt400IbmAuthenticator` 登录必须用 `host`；只配 `jdbc-url` 不够 |
| 可选：`write-groups` 为空时警告 | 提醒生产当前是只读 |
| 可选：`reset-accounts` 缺失时警告 | 提醒改密功能不可用 |

对应测试：

- `strictModeStartsWithNoStaticClients`：`clients=[]` + 其他配置齐全 → 不抛异常。
- `strictModeRefusesServerWithoutHost`：`mock=false`、`host` 空 → 抛异常。
- `strictModeRefusesMockServer`：`mock=true` → 抛异常。

### 3.3 `api/deploy/ibmi/start.sh`（必改）

当前 `SPRING_PROFILES_ACTIVE` 默认为空。漏设时应用会用主配置的 mock 值启动，`strict=false`，不会报错。

改为：

```sh
SPRING_PROFILES_ACTIVE="${SPRING_PROFILES_ACTIVE:-prod}"
```

这样 IBM i 上默认就是生产配置；本地开发不走 `start.sh`，不受影响。需要临时用别的 profile 时在 `env.sh` 覆盖。

### 3.4 控制库/审计库失败即停（建议本轮做）

`ControlSchemaService.init()` 和 `AuditService.init()` 现在捕获异常后只打 warning。生产库连不上时应用仍会启动，管理台和审计随后才报错。

改动：

- `ControlSchemaService` 注入 `SecurityProperties`；`strict=true` 时把异常重新抛出。
- `AuditService` 注入 `SecurityProperties`；`strict=true` 时把建表失败重新抛出。
- `AuditService.record()` 保持 best-effort，不因审计写失败中断业务请求；但要在日志里保留错误。

验证：用错误的 `CONTROL_DB_URL` 启动 prod profile，应在启动阶段失败，而不是等到第一次请求。

### 3.5 `ServerDataSourceConfig`（建议）

当前跳过条件只看 `host`：

```java
if (!def.isMock() && (def.getHost() == null || def.getHost().isBlank())) { ... }
```

改为 `host` 和 `jdbc-url` 都为空才跳过。否则只配 `jdbc-url` 的服务器会被误跳过，最后抛 “No IBM i servers configured”。

### 3.6 文档（必改）

| 文件 | 改动 |
|---|---|
| `docs/DEPLOYMENT.md` | 删除 `ibmiops` 组件和 `ADMIN/123` 说明；生产启动加 `--spring.profiles.active=prod`；3.4 外部配置改成四台真实服务器；补环境变量表；链接 `PRODUCTION_CHECKLIST.md` |
| `api/SECURITY.md` | 严格检查清单加入 mock 鉴权、mock 服务器、H2 控制/审计库；client 改为“管理台创建，库里只存 BCrypt”；补 prod profile 说明 |
| `api/deploy/ibmi/README.md` | `env.sh` 示例补 `SPRING_PROFILES_ACTIVE=prod`、`JWT_RSA_*`、`CONTROL_DB_*`、`AUDIT_DB_*`、各服务器 `*_HOST`/`*_DB_USER`/`*_DB_PASS`；`SPRING_PROFILES_ACTIVE` 默认值改为 `prod` |
| `docs/ADMIN_CONSOLE.md` | 第 326 行“通过 `app.control.jdbc-url` 配置”已实现，补一句“控制表不再依赖审计库” |
| `docs/ANALYSIS_REPORT_20261214.md` | 4.1 状态从“已修”改为“已实现，待生产验证”；补本计划剩余项 |

## 4. 配置项清单

### 4.1 必填环境变量

| 变量 | 用途 | 示例 |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | 启用 prod | `prod` |
| `JWT_RSA_PRIVATE_KEY` | JWT 签名私钥 | `$(cat jwt-private.pem)` |
| `JWT_RSA_PUBLIC_KEY` | JWT 验签公钥 | `$(cat jwt-public.pem)` |
| `CONTROL_DB_URL` | 控制库 | `jdbc:as400://host;prompt=false;currentSchema=LIBAAA` |
| `CONTROL_DB_USER` / `CONTROL_DB_PASS` | 控制库账号 | 需建表权限 |
| `AUDIT_DB_URL` | 审计库 | `jdbc:as400://host;prompt=false;currentSchema=LIBAAA` |
| `AUDIT_DB_USER` / `AUDIT_DB_PASS` | 审计库账号 | 需建表权限 |
| `US400CND_HOST` / `US400CND_DB_USER` / `US400CND_DB_PASS` | 业务服务器 | 按实际 |
| `US400HKD_HOST` / `US400HKD_DB_USER` / `US400HKD_DB_PASS` | 业务服务器 | 按实际 |
| `US400CND_SECADM_USER` / `US400CND_SECADM_PASS` | 改密/重置 | 需要改密时填 |
| `CORS_ALLOWED_ORIGINS` | 跨域来源 | 同源部署留空 |
| `SWAGGER_ENABLED` | 接口文档 | `false` |
| `LOG_FILE` | 日志路径 | `/home/ibmiapi/logs/ibmirestapi.log` |

### 4.2 生产固定值

| 配置项 | 值 | 说明 |
|---|---|---|
| `app.auth.mock` | `false` | 使用 jt400 |
| `app.auth.write-groups` | `[]` | 默认只读；需要写时填真实组 |
| `app.security.strict` | `true` | 配置不安全拒绝启动 |
| `app.security.clients` | `[]` | 管理台创建 client |
| `springdoc.api-docs.enabled` | `false` | 不暴露接口清单 |
| `springdoc.swagger-ui.enabled` | `false` | 同上 |
| `server.forward-headers-strategy` | `framework` | 反向代理下 HSTS 生效 |

### 4.3 不要出现在生产配置里的值

- `ADMIN / 123`、`QSECOFR / qsecofr-pass`、`ADMIN1 / admin-pass`
- `change-me-iops`、`change-me-ai`、`change-me-cnd`
- `jdbc:h2:mem:...`
- `mock: true`
- 明文 client secret

## 5. 测试计划

### 5.1 自动化

| 检查 | 命令 | 通过标准 |
|---|---|---|
| 编译 | `cd api && mvn -q -DskipTests package` | 成功 |
| 全量测试 | `cd api && mvn -q test` | 现有 52 个 + 新增用例全部通过 |
| 启动检查单测 | `mvn -q -Dtest=SecurityStartupValidatorTest test` | 覆盖空 client、缺 host、mock 服务器 |
| prod 配置回归 | `mvn -q -Dtest=ProductionProfileConfigTest test` | `application-prod.yml` 无 mock、无 H2、无明文 secret |

`ProductionProfileConfigTest` 用 `YamlPropertySourceLoader` 读取 `application-prod.yml`，断言：

- `app.auth.mock=false`
- `app.security.strict=true`
- `app.security.clients` 为空
- 每个 `app.servers.*.mock=false`
- 每个 `app.servers.*.jdbc-url` 以 `jdbc:as400` 开头
- `app.control.jdbc-url` / `app.audit.jdbc-url` 含 `${CONTROL_DB_URL}` / `${AUDIT_DB_URL}`

### 5.2 手工

| 场景 | 操作 | 预期 |
|---|---|---|
| 开发模式 | `mvn spring-boot:run` | 正常启动，mock 账号可登录 |
| prod 缺环境变量 | `java -jar ... --spring.profiles.active=prod` | 启动失败，日志指出缺 `JWT_RSA_PRIVATE_KEY` 或 `CONTROL_DB_URL` |
| prod 仍 mock | 临时保留 `app.servers.*.mock=true` | 启动失败，日志指出 mock 服务器 |
| prod H2 | 临时把 `AUDIT_DB_URL` 设为 `jdbc:h2:mem:x` | 启动失败，日志指出 H2 |
| prod 正常 | 配齐环境变量 | 启动成功，日志无 `SECURITY WARNING` |
| 固定密钥 | 启动两次 | 第一次的 token 重启后仍可用 |
| 控制库断开 | 启动时把 `CONTROL_DB_URL` 指向错误主机 | 启动阶段失败（3.4 完成后） |

## 6. 上线检查清单

按顺序执行，每步留记录。可与 `docs/PRODUCTION_CHECKLIST.md` 合并使用。

### 6.1 构建前

- [ ] 确认上线服务器清单、库名、表白名单。
- [ ] 确认哪些服务器允许改密，准备 `*SECADM` 账号。
- [ ] 确认控制库和审计库位置、`currentSchema`、保留策略。
- [ ] 生成 RSA 密钥对，私钥权限 600。
- [ ] 检查控制库 `IBMI_SERVER` 表：有旧 mock 行就清理或改正。

### 6.2 构建与配置

- [ ] `mvn -q -DskipTests package`，记录 jar SHA-256。
- [ ] `application-prod.yml` 检查：无 `mock: true`、无 `jdbc:h2`、无 `change-me-*`、无 `ADMIN/123`。
- [ ] `env.sh` 权限 600，包含第 4.1 节全部变量。
- [ ] `SPRING_PROFILES_ACTIVE=prod`（或依赖 `start.sh` 默认值）。
- [ ] `SWAGGER_ENABLED=false`。
- [ ] `CORS_ALLOWED_ORIGINS` 只在跨域部署时设置。

### 6.3 数据库

- [ ] 控制库账号可连接，`currentSchema` 正确。
- [ ] 控制库账号有建表权限，或控制表已手工创建。
- [ ] 审计库账号可连接，有建表权限，或 `AUDIT_LOG` 已手工创建。
- [ ] 业务账号只有需要的表权限，不是 `*ALLOBJ`。
- [ ] 控制库/审计库已有备份作业。

### 6.4 启动

- [ ] `SBMJOB` 启动，`WRKACTJOB` 看到作业。
- [ ] 日志无 `SECURITY WARNING`。
- [ ] 日志出现 `Registered IBM i server ... (mock=false, ...)`，服务器数量正确。
- [ ] `GET /actuator/health` 返回 `UP`。
- [ ] `GET /v3/api-docs` 返回 404 或 401。

### 6.5 功能

- [ ] 用真实 IBM i 账号登录管理台。
- [ ] 管理台创建第一个 API client，保存返回的 secret。
- [ ] 用该 client 申请 token，调用 `GET /api/v1/servers`。
- [ ] 调用一台服务器的 `GET /api/v1/servers/{id}/ibmi/system`。
- [ ] 调用订单/客户/日历接口，确认 capability 和 scope 正确。
- [ ] 确认 `ADMIN/123` 登录失败。
- [ ] 确认 mock 服务器不在列表里。
- [ ] 确认菜单授权生效：把某菜单设为 NONE，重新登录后接口返回 403。

### 6.6 持久化与重启

- [ ] 触发一次写操作，确认 `AUDIT_LOG` 有新行。
- [ ] 重启应用，确认审计行还在。
- [ ] 重启前签发的 token 仍可用。
- [ ] 重启后服务器列表与配置一致。

### 6.7 回滚

- [ ] 保留上一版 jar 和上一版外部配置。
- [ ] 回滚步骤：停作业 → 换回旧 jar/配置 → 启动 → 验证 health 和登录。
- [ ] 控制表变更向前兼容，回滚不需要删表。

## 7. 风险与待定

| 风险 | 影响 | 处理 |
|---|---|---|
| 忘记启用 prod profile | 用 mock 配置启动，`strict=false` 不报错 | `start.sh` 默认 `prod`；启动日志打印 active profiles |
| profile 合并保留 H2 `jdbc-url` | 服务器仍连 H2 | prod 配置显式写 `jdbc-url`；`ProductionProfileConfigTest` 断言 |
| 控制库旧行覆盖 yml | 改了配置不生效 | 上线前检查 `IBMI_SERVER`；管理台删除旧行 |
| `write-groups` 是静态表 | 生产默认只读，写功能不可用 | 本轮接受只读；需要写时填真实组，后续做 IBM i 组查询 |
| 空 client 列表 | 上线后没有 API client | 管理台登录不依赖 client；上线第一步创建 |
| 控制/审计库无建表权限 | 启动或首次写入失败 | 上线前授权或手工建表；3.4 让失败发生在启动阶段 |
| `CORS_ALLOWED_ORIGINS` 空字符串 | 可能被绑定成 `[""]` | 启动验证；必要时改成 `allowed-origins: []` 默认 |
| 审计写入失败只打日志 | 审计缺口 | 本轮接受；后续加指标/告警 |

## 8. 工作量

| 部分 | 预估 |
|---|---|
| `application-prod.yml` 补服务器/client | 0.5 天 |
| Validator 空 client + host 检查 + 测试 | 0.5 天 |
| `start.sh` 默认 prod | 0.1 天 |
| 控制/审计库失败即停 | 0.5 天 |
| 文档更新 | 0.5 天 |
| 上线演练 | 0.5 天 |
| 合计 | 2–2.5 天 |
