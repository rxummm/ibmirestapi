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

## 5. 前端

- 菜单：按 `level` 渲染（2 可用、1 需授权、0 隐藏）。
- 按钮：`v-permission="'orders.delete'"`（门户已实现）。
- 前端隐藏只是体验，后端 `@perm.can` 才是边界。

## 6. 新增权限

1. 在 `MENU` 增加一行（`MENU_TYPE=ACTION`，`PARENT_KEY` 指向菜单）。
2. 在需要使用它的接口加 `@PreAuthorize("@perm.can('...')")`。
3. 前端用 `v-permission`。
4. 通过管理台给 USER/GROUP 授权，或让用户申请。

## 7. 区域、审批范围与冷却期

- **ZONE 二分**（`MENU.ZONE`）：
  - `PUBLIC`：公共菜单，始终 `level=2`（帮助、关于等）；
  - `WORK`：业务菜单，可自助申请；
  - `OPS`：保留值，当前双应用架构下不使用；
  - 父子节点必须同 ZONE，否则拒绝启动 / 返回 400。
- **申请目录**只返回 `WORK` 区菜单。
- **审批人范围**：`PRIMARY`（GROUP 范围命中菜单归属组，业务审批）与 `FALLBACK`（ZONE/ALL 范围，IT 兜底）；审批接口返回 `approverScope`。
- **申请冷却期**：同一用户对同一菜单被拒绝后，`app.access.reject-cooldown-days`（默认 7）天内不能再次提交。
- **启动巡检**（`AccessConsistencyChecker`）：孤立授权、未知组主体、WORK 菜单无审批人、某组只有 1 名审批人、超过 7 天的 PENDING 都会以 `ACCESS CONSISTENCY` 前缀告警；父子 ZONE 不一致直接拒绝启动。
