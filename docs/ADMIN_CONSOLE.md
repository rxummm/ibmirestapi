# 管理台与改密设计（web/ 与 ibmiops）

> 状态：设计稿
> 更新日期：2026-12-14
> 分工：`ibmirestapi/web` = 管理员重置他人密码（B）；`ibmiops` = 本人改密（A）。

## 1. 目标与范围

### web/ 管理台（B：管理员重置密码）

- 用 **IBM i（AS400）账号** 登录；
- 管理员给**其他用户**重置密码，连接账号需要 `*SECADM`；
- 后续扩展：服务器注册表、client 权限、审计查询。

### ibmiops（A：本人改密）

- 选择服务器、输入用户名；
- 必须提供**当前密码**，修改自己的密码；
- 不需要管理员身份。

### 不在范围

- 任意 SQL / CL 命令 / 文件写入控制台（红线不变）；
- 无当前密码、无权限的“万能改密”。

## 2. 信任边界

```
web 管理台（Vue 3）
   │ HTTPS：AS400 账号登录（仅一次）
   ▼
web 管理 API（BFF，Java 11）
   │ 管理 JWT（ibmi.admin）
   │ 重置时使用：配置的 *SECADM 连接账号
   ▼
ibmirestapi ──> IBM i / Db2（目标服务器）
```

```
ibmiops（Vue 3）
   │ HTTPS：服务器 + 用户名 + 当前密码 + 新密码
   ▼
ibmiops BFF（Java 11）
   │ 服务 JWT（ibmi.read）
   ▼
ibmirestapi ──> 一次性 AS400 连接（目标用户 + 当前密码）
                └─ QSYCHGPRF 改密
```

原则：

- IBM i 密码只在单个请求中出现，**不落库、不进日志、不放浏览器存储**。
- 管理台浏览器只持有本系统签发的管理 JWT。
- 改密操作一律审计（密码打码）。

## 3. 管理员登录（web/）

### 3.1 流程

1. 登录页：选择服务器 → 输入 IBM i 用户名、密码。
2. 后端 jt400 验证：
   ```java
   AS400 system = new AS400(host, user, password);
   system.authenticate(null, null);   // 失败抛异常
   system.disconnectAllServices();
   ```
3. 校验管理员白名单。
4. 签发管理 JWT，前端进入管理台。

### 3.2 管理员资格

只验证 IBM i 账号和密码，不检查 `*SECADM` 等特殊权限。

- 管理台在部署上只对管理员开放（内网、访问控制），由运维策略保证使用者是管理员。
- 登录成功后，管理 JWT 的 `servers` claim 只包含**本次登录的服务器**；要管理其他服务器，就在那台服务器上重新登录。
- 注意：这意味着任何有效的 IBM i 账号都能换到管理 token，必须确保管理端口不对普通用户开放。

### 3.3 管理 JWT

```json
{
  "iss": "ibmirestapi",
  "aud": "ibmi-api",
  "sub": "ADMIN1",
  "type": "admin",
  "auth_server": "US400CND",
  "scope": "ibmi.admin ibmi.read",
  "servers": ["US400CND", "US400HKD", "US400CN", "US400HK"],
  "iat": 1797170000,
  "exp": 1797170900,
  "jti": "..."
}
```

- 短有效期（默认 15 分钟）。
- `servers` 来自白名单，决定能对哪些服务器执行管理操作。

### 3.4 接口

```
GET  /api/v1/admin/auth/servers     # 登录页用：只返回 serverId + description
POST /api/v1/admin/auth/login       # { serverId, username, password }
GET  /api/v1/admin/auth/me
```

登录失败统一提示：

```json
{ "code": "INVALID_CREDENTIALS", "message": "用户名或密码不正确", "traceId": "..." }
```

不区分“用户不存在”和“密码错误”。

## 4. 改密设计

### 4.1 web/：管理员重置他人密码（B）

页面字段：

```
服务器（下拉，范围由管理 token 决定）
目标用户名
新密码
确认新密码
原因/工单号（审计用，必填）
[ ] 要求用户下次登录修改密码
```

> 管理 token 覆盖全部已注册服务器，所以可以在一台服务器登录后管理其他服务器。若以后收紧为单服务器 token，前端会自动只剩当前服务器。

后端规则：

1. 调用方必须是管理 JWT（`ibmi.admin`）。
2. 目标服务器必须在 `servers` claim 内。
3. 使用该服务器配置的**高权限连接账号**（需 `*SECADM`）连接 IBM i：
   ```yaml
   app:
     admin:
       reset-accounts:
         US400CND:
           username: ${US400CND_SECADM_USER}
           password: ${US400CND_SECADM_PASS}
   ```
   凭据只从环境变量注入。
4. 调用 `QSYS/QSYCHGPRF` 修改目标用户密码（调用者有 `*SECADM` 时可免旧密码）。
5. 目标用户保护：
   - 默认拒绝 `QSECOFR`、`QSYS`、`QSYSOPR`、`QSRV*` 等系统 profile；
   - 目标用户拥有 `*SECADM`/`*SECOFR` 时需要额外开关；
   - 不能重置自己（自己走 ibmiops 的 A 流程）。
6. 审计：管理员、服务器、目标用户、原因、结果、traceId。

接口：

```
POST /api/v1/admin/servers/{serverId}/users/{username}/password-reset
```

```json
{
  "newPassword": "******",
  "confirmPassword": "******",
  "reason": "ticket-12345",
  "forceChangeAtNextLogin": true
}
```

### 4.2 ibmiops：本人改密（A）

页面字段：

```
服务器（必选）
用户名
当前密码
新密码
确认新密码
```

后端规则：

1. 使用**目标用户 + 当前密码**建立一次性 jt400 连接；认证失败即拒绝。
2. 认证成功后调用 `QSYCHGPRF`（旧密码、新密码）。
3. 不保存任何密码；连接用完关闭。
4. 失败提示不泄露账号是否存在。
5. 成功后要求重新登录。

接口（BFF 代理）：

```
POST /bff/password
```

上游 API：

```
POST /api/v1/auth/password
```

```json
{
  "serverId": "US400CND",
  "username": "USER1",
  "currentPassword": "******",
  "newPassword": "******",
  "confirmPassword": "******"
}
```

该端点需要服务 JWT（`ibmi.read`，由 ibmiops BFF 提供），并限流。

### 4.3 IBM i 实现

推荐 `QSYS/QSYCHGPRF`，通过 jt400 `ProgramCall` 调用：

```java
AS400 system = new AS400(host, username, currentPassword);
system.authenticate(null, null);

ProgramCall pgm = new ProgramCall(system, "/QSYS.LIB/QSYCHGPRF.PGM", parameters);
pmg.run();
```

- 不使用 `CHGPWD` 命令拼接密码（容易进作业日志）。
- 密码可能是 10 或 128 字节（取决于密码级别），**参数格式在实现时以 IBM i API 文档为准**。
- 密码规则由 IBM i 校验；前端只提示。
- 密码用 `char[]` 传递并清零；DTO 的 `toString` 不得输出密码。

### 4.4 错误码

| HTTP | code | 场景 |
|---|---|---|
| 400 | `PASSWORD_POLICY_VIOLATION` | IBM i 拒绝新密码 |
| 400 | `PASSWORD_MISMATCH` | 两次输入不一致 |
| 401 | `INVALID_CREDENTIALS` | 当前密码错误 |
| 403 | `RESET_NOT_ALLOWED` | 无权限 / 目标受保护 |
| 404 | `SERVER_NOT_FOUND` | 服务器不存在 |
| 429 | `TOO_MANY_ATTEMPTS` | 频率限制 |

## 5. 前端页面

技术栈统一：Vue 3 + Vite + Element Plus + Pinia + Vue Router + Axios。

### web/

| 路由 | 页面 |
|---|---|
| `/login` | 服务器下拉 + 用户名 + 密码 |
| `/admin` | 布局（管理员、服务器、token 剩余时间） |
| `/admin/password-reset` | 重置他人密码 |
| `/admin/servers` | 服务器管理（后续） |
| `/admin/clients` | 调用方管理（后续） |
| `/admin/audit` | 审计（后续） |

### ibmiops

| 路由 | 页面 |
|---|---|
| `/password` | 本人改密（服务器、用户名、当前密码、新密码、确认） |

约定：

- 密码框 `type=password`，`autocomplete="current-password"` / `"new-password"`；
- JWT 只存 sessionStorage（刷新可恢复，关闭标签页清除）；
- 401 统一回登录页；
- 不显示完整 JWT；
- 统一错误拦截。

## 6. 配置项

```yaml
app:
  admin:
    jwt-ttl: 15m
    allow-privileged-target-reset: false
    reset-accounts:
      US400CND:
        username: ${US400CND_SECADM_USER:}
        password: ${US400CND_SECADM_PASS:}
      US400HKD:
        username: ${US400HKD_SECADM_USER:}
        password: ${US400HKD_SECADM_PASS:}
```

## 7. 安全清单

- [ ] 全链路 HTTPS，管理端口只在内网。
- [ ] IBM i 密码不落库、不写日志、不进 URL、不存 localStorage。
- [ ] 登录失败信息不泄露用户是否存在。
- [ ] 登录/改密限流 + 失败审计。
- [ ] 密码字段 `char[]` 并清零。
- [ ] 重置他人密码必须有 `*SECADM` 连接账号 + 管理 JWT + 原因字段。
- [ ] 默认保护系统 profile 和高权限 profile。
- [ ] 所有改密操作审计（密码打码）。
- [ ] 不把 IBM i 密码转发给其他服务。

## 8. 测试策略

抽象接口，生产用 jt400，测试用 mock：

```java
public interface IbmAuthenticator {
    void authenticate(String serverId, String user, char[] password);
    void changePassword(String serverId, String user, char[] oldPwd, char[] newPwd);
    void resetPassword(String serverId, String user, char[] newPwd);
}
```

覆盖：登录成功/失败、白名单外、本人改密成功/当前密码错、管理员重置成功、无 `*SECADM`、目标 profile 受保护、限流。

## 9. 实施阶段

| 阶段 | 内容 |
|---|---|
| A1 | 后端：`IbmAuthenticator`（jt400 + mock）、管理登录、管理 JWT |
| A2 | 后端：管理员重置密码（QSYCHGPRF、*SECADM 连接、目标保护、审计、限流） |
| A3 | 后端：ibmiops 本人改密端点（一次性连接 + 当前密码） |
| A4 | 前端：web 登录/布局/重置页；ibmiops 改密页 |
| A5 | 测试 + mock 联调 |
| A6 | 真实 IBM i 验证（US400CND） |
| A7 | 扩展：服务器/client 管理、审计查询 |

## 10. 配置迁库设计（阶段 2 前置）

现状：服务器与 client 注册表在 `application.yml`，管理台只能只读。要支持新建/禁用/轮换 secret，必须先把配置迁到控制库。

控制库：独立 Db2 for i 库（例如 `IBMIADMIN`），或与审计表同库；通过 `app.control.jdbc-url` 配置。

建议表结构：

```
IBMI_SERVER          (SERVER_ID PK, DESCRIPTION, HOST, PORT, DEFAULT_LIBRARY,
                      MOCK, POOL_SIZE, ENABLED, CREATED_AT, UPDATED_AT)
IBMI_SERVER_CAPABILITY (SERVER_ID, CAPABILITY, PRIMARY KEY (SERVER_ID, CAPABILITY))
IBMI_SERVER_TABLE      (SERVER_ID, LIBRARY, TABLE_NAME, PRIMARY KEY (SERVER_ID, LIBRARY, TABLE_NAME))
API_CLIENT             (CLIENT_ID PK, SECRET_HASH, ENABLED, CREATED_AT, UPDATED_AT)
API_CLIENT_SCOPE       (CLIENT_ID, SCOPE, PRIMARY KEY (CLIENT_ID, SCOPE))
API_CLIENT_SERVER      (CLIENT_ID, SERVER_ID, PRIMARY KEY (CLIENT_ID, SERVER_ID))
MENU                   (MENU_KEY PK, PARENT_KEY, TITLE_KEY, PATH, ICON, SORT_NO, ZONE, ENABLED)
ACCESS_GRANT           (ID PK, SUBJECT_TYPE, SUBJECT_ID, MENU_KEY, CAP, SOURCE, STATUS,
                        REASON, EXPIRY_AT, CREATED_AT, UPDATED_AT,
                        UNIQUE (SUBJECT_TYPE, SUBJECT_ID, MENU_KEY))
AUDIT_LOG              (见实现)
```

迁移步骤：

1. **2.1 控制库 + 审计表**（阶段 1 先做审计库，验证连接与表结构）。
2. **2.2 Client 表 + 只读 API**：secret 只存 BCrypt 哈希；列表接口永远只返回掩码。
3. **2.3 Server 表 + 只读 API**：从库加载注册表，yml 只作为 bootstrap/fallback。
4. **2.4 写操作**：
   - Client 新建/禁用/轮换 secret（返回一次明文）；
   - Server 新增/修改（host 变更需要重建连接池）；
   - 能力、白名单表维护。
5. **2.5 动态连接池**：路由数据源支持运行时创建/关闭 Hikari 池，并提供 `reload` 事件（参考 iOpsDesk 的权限热加载）。
6. **2.6 管理 UI**：在 5174 增加上述页面。

安全约定：

- 所有写操作要求 `ibmi.admin` 管理 JWT，并记录审计（旧值/新值，secret 只记“已轮换”）。
- secret 只在创建/轮换时返回一次。
- 修改配置不重启进程；失败可回滚到库中上一版本。
- yml 与库并存时，库优先，并记录来源。

## 11. 菜单、审批人与通知中心（控制库扩展）

### 11.1 菜单定义 CRUD（`ibmi.admin`）

```
POST   /api/v1/admin/access/menus             { menuKey, parentKey, titleKey, path, icon, sortNo, zone }
PATCH  /api/v1/admin/access/menus/{menuKey}   # 只传需要修改的字段
DELETE /api/v1/admin/access/menus/{menuKey}
```

- `menuKey` 必填且唯一（大小写不敏感）；`parentKey` 若存在必须是已有菜单；`zone` 默认 `WORK`。
- 删除时若存在子菜单或 `ACCESS_GRANT` 引用则拒绝。

### 11.2 审批人名单（`ibmi.admin`）

```
GET    /api/v1/admin/access/approvers
POST   /api/v1/admin/access/approvers         { scopeType: "ALL|ZONE|GROUP", scopeId, username, remark }
DELETE /api/v1/admin/access/approvers/{id}
```

- 配置了启用（`ENABLED='Y'`）的审批人后，只有命中当前管理员用户名的审批人可以批准/拒绝：
  `ALL` 匹配全部；`ZONE` 匹配菜单 `ZONE`（默认 `WORK`）；`GROUP` 匹配菜单归属组（该菜单上的 `GROUP` 授权主体，无归属组时不匹配）。
- 没有配置审批人时保持原行为（任何 `ibmi.admin` 都可以）；任何人都不能批准自己的申请。

```sql
ACCESS_APPROVER (ID PK, SCOPE_TYPE, SCOPE_ID, USERNAME, ENABLED, REMARK, CREATED_AT,
                 UNIQUE (SCOPE_TYPE, SCOPE_ID, USERNAME))
```

### 11.3 通知中心（登录用户）

```
GET  /api/v1/user/notifications?page=0&size=20
GET  /api/v1/user/notifications/unread-count
POST /api/v1/user/notifications/{id}/read
POST /api/v1/user/notifications/read-all
```

- 申请被批准/拒绝时自动给申请人写入一条通知（`LINK=/access`）。
- 所有读写都以 JWT `sub` 为条件，只能操作自己的通知。

```sql
NOTIFICATION (ID PK, USERNAME, TITLE, CONTENT, LINK, READ_FLAG, CREATED_AT)
```

