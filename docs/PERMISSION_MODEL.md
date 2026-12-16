# 权限模型

> 日期：2026-12-14
> 相关：`ADD_MENU_GUIDE.md`、`USER_PORTAL.md`、`ADMIN_CONSOLE.md`

## 1. 权限数据

控制库（`app.control.jdbc-url`）：

```
MENU          (MENU_KEY, PARENT_KEY, TITLE_KEY, PATH, ICON, SORT_NO, ZONE, MENU_TYPE, ENABLED)
              MENU_TYPE = MENU（导航）| ACTION（按钮级权限）
ACCESS_GRANT  (SUBJECT_TYPE, SUBJECT_ID, MENU_KEY, CAP, SOURCE, STATUS, EXPIRY_AT, ...)
              SUBJECT_TYPE = USER | GROUP | EVERYONE
              CAP = USE（可用）| VIEW（可见需授权）| NONE（隐藏/封禁）
ACCESS_REQUEST(USERNAME, MENU_KEY, REQUEST_TYPE=GRANT|REVOKE, STATUS, ...)
ACCESS_APPROVER(SCOPE_TYPE=ALL|ZONE|GROUP, SCOPE_ID, USERNAME, ...)
```

示例权限键：

```
core.home / core.data / core.query     菜单
orders.list                            菜单
orders.edit / orders.delete            按钮
orders.export / orders.import          按钮
calendar.manage                        菜单
calendar.sync / calendar.event         按钮
```

## 2. 求值

对每个主体、每个权限键：

```
base = max(EVERYONE 授权, 所有 GROUP 授权)
个人 NONE 压过一切；否则 level = max(base, 个人授权)
可见项的祖先至少为 VIEW
```

`level = 2` 才表示可用。

## 3. 令牌与校验

- 登录时计算 `permissions`（level=2 的权限键）写入 JWT claim。
- 后端接口用 `@PreAuthorize("@perm.can('orders.delete')")`。
- `*` 表示全部权限（管理员令牌）。
- 权限变更在**下次登录**生效（令牌 30 分钟）。

## 4. 兼容与兜底

- OAuth client 仍用 scope 注册；签发时按映射生成 `permissions`（过渡期）。
- ACL 未配置时：所有菜单视为可用；但**写权限（orders.edit/delete/import/export、calendar.sync/event）仍要求 `write-groups` 组**，避免兜底绕过写限制。
- 管理台接口继续使用 `ibmi.admin` scope（管理员域）。

### 4.1 jt400 命令/程序白名单

- 维护位置：控制库 `COMMAND_WHITELIST` / `PROGRAM_WHITELIST`（V6 迁移），只使用 `ENABLED = 'Y'` 的行。
- 回退：控制库为空或不可用时使用 `app.commands.allowed` / `app.programs.allowed`；两者都为空则全部拒绝。
- 管理接口：`GET/POST/DELETE /api/v1/admin/jt400/commands` 与 `/programs`，仅 `ibmi.admin`；写操作审计操作者、旧值/新值、备注。
- 缓存：30 秒，管理端新增/删除后立即失效。
- 执行：内部服务 `Jt400CommandService` / `Jt400ProgramService` 仍必须先过白名单，执行后断开会话；没有对外执行接口。

## 5. 前端

- 菜单：按 `level` 渲染（2 可用、1 需授权、0 隐藏）。
- 按钮：`v-permission="'orders.delete'"`（门户已实现）。
- 前端隐藏只是体验，后端 `@perm.can` 才是边界。

## 6. 新增权限

1. 在 `MENU` 增加一行（`MENU_TYPE=ACTION`，`PARENT_KEY` 指向菜单）。
2. 在需要使用它的接口加 `@PreAuthorize("@perm.can('...')")`。
3. 前端用 `v-permission`。
4. 通过管理台给 USER/GROUP 授权，或让用户申请。

## 7. 身份层次：登录用户 vs 服务账号

| 场景 | 使用的 IBM i 身份 |
|---|---|
| 登录验证 | **用户自己的 AS400 账号密码**（一次性 `AS400.authenticate`） |
| 之后的业务查询/更新（JDBC 连接池） | **服务器注册表里配置的服务账号**，不是登录用户 |
| 本人改密 | 用户本人 + 当前密码（一次性连接） |
| 管理员重置密码 | 配置的 `*SECADM` 账号 |
| 用户组解析 | 服务器配置账号（jt400） |
| AI / MCP 调用 | client 凭据换来的 token，与 IBM i 用户无关 |

**后果**：所有用户共享同一个 IBM i 服务账号，IBM i 自身的对象权限无法区分用户；用户级控制完全依赖应用权限（`ACCESS_GRANT` / `permissions`）。

**凭证写在哪里**：
- 开发/默认：`api/src/main/resources/application.yml`
  ```yaml
  app:
    servers:
      US400CND:
        username: ${US400CND_DB_USER:sa}
        password: ${US400CND_DB_PASS:}
  ```
- 生产：通过环境变量或密钥管理注入（推荐），也可写在外部配置文件。
- 控制库 `IBMI_SERVER`：**目前没有 USERNAME/PASSWORD 列**（已知缺口）。当控制库成为服务器注册表的权威来源时，需要在其中保存账号，或保存“密钥引用”（如 `PASSWORD_REF` 指向环境变量/密钥名）。

**密码必须明文吗**：
- JDBC 连接需要**可还原的密码**，因此不能像 client secret 那样用 BCrypt 哈希；
- 保护方式是**不落盘/不提交**：环境变量、密钥管理、文件权限最小化；
- 可比较的凭据（client secret、用户密码校验）才使用哈希。

## 8. 区域、审批范围与冷却期

- **ZONE 二分**（`MENU.ZONE`）：
  - `PUBLIC`：公共菜单，始终 `level=2`（帮助、关于等）；
  - `WORK`：业务菜单，可自助申请；
  - `OPS`：保留值，当前双应用架构下不使用；
  - 父子节点必须同 ZONE，否则拒绝启动 / 返回 400。
- **申请目录**只返回 `WORK` 区菜单。
- **审批人范围**：`PRIMARY`（GROUP 范围命中菜单归属组，业务审批）与 `FALLBACK`（ZONE/ALL 范围，IT 兜底）；审批接口返回 `approverScope`。
- **申请冷却期**：同一用户对同一菜单被拒绝后，`app.access.reject-cooldown-days`（默认 7）天内不能再次提交。
- **启动巡检**（`AccessConsistencyChecker`）：孤立授权、未知组主体、WORK 菜单无审批人、某组只有 1 名审批人、超过 7 天的 PENDING 都会以 `ACCESS CONSISTENCY` 前缀告警；父子 ZONE 不一致直接拒绝启动。
