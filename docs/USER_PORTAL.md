# 用户门户设计（ibmiportal）

> 状态：设计稿 / 开始实现
> 更新日期：2026-12-14
> 相关：`PROJECT_PLAN.md`、`ADMIN_CONSOLE.md`、`WEB_UI_REFERENCE.md`

## 1. 目标

为普通 IBM i 用户提供门户：

- 选择服务器并用 IBM i（AS400）账号登录；
- 登录后按“所选服务器提供的能力 + 用户权限”渲染菜单；
- 提供业务页面（数据浏览、通用查询、订单、客户等）；
- 修改本人密码；
- 中英文界面。

与另外两个前端的定位：

| 项目 | 端口 | 使用者 | 说明 |
|---|---|---|---|
| `ibmiportal`（新） | 5175 / BFF 8082 | 普通用户 | 本设计 |
| `ibmirestapi/web` | 5174 | 管理员 | API 管理、重置他人密码 |
| `ibmiops` | 5173 / BFF 8081 | 开发/运维 | 内部测试台，上线初期内网保留 |

最终权限目标是 **C 方案**：按用户、组做精细菜单权限控制。

## 2. 项目结构

```
D:\AS400\ibmiportal\
├── portal-backend\      # BFF，Spring Boot 2.7.18 / Java 11，端口 8082
└── portal-frontend\     # Vue 3 + Vite + Element Plus，端口 5175
```

`ibmirestapi` 保持独立，门户只通过 HTTP 调用它。

## 3. 架构

```
用户浏览器
  │  httpOnly Cookie（门户会话）
  ▼
portal-frontend (5175)
  │  /portal/**（同源，Vite 代理）
  ▼
portal-backend (8082, BFF)
  │  Bearer 用户 JWT
  ▼
ibmirestapi (8080)
  │  多服务器路由
  ▼
IBM i / Db2 for i（选中服务器）
```

原则：

- 浏览器不接触 IBM i 凭据或 JWT；
- BFF 持有用户 JWT（httpOnly Cookie），代表用户调用 API；
- 切换服务器必须重新登录（各服务器用户目录独立）。

## 4. 身份与会话

### 登录流程

1. 登录页选择服务器，输入 IBM i 用户名/密码。
2. BFF 调用 `POST /api/v1/user/auth/login`。
3. API 用 jt400 验证账号，签发用户 JWT：
   ```json
   {
     "sub": "USER1",
     "type": "user",
     "auth_server": "US400CND",
     "scope": "ibmi.read",
     "servers": ["US400CND"],
     "exp": 1797170900
   }
   ```
4. BFF 将 JWT 放进 httpOnly Cookie（`SameSite=Lax`，生产 `Secure`），后续请求自动转发。

### 规则

- 用户 JWT 短有效期（30 分钟），过期重新登录。
- 不提供 refresh token（第一版）。
- 服务器切换 = 清会话 + 重新登录。
- 登录失败信息不区分“用户不存在 / 密码错误”。

## 5. 菜单与权限

### 阶段 1（现在）：能力派生 + 可配置覆盖

- `core`：服务器信息、数据浏览、通用查询。
- `orders`：订单页面（仅在该服务器声明能力时出现）。
- `customers`：客户页面。
- 权限判断抽象为 `MenuService` 接口，方便后续替换。

菜单项结构：

```json
{
  "menuKey": "core.libraries",
  "titleKey": "menu.libraries",
  "path": "/data",
  "icon": "Folder",
  "children": []
}
```

### 最终目标（C 方案）：ACCESS_GRANT 三值授权

参考 iOpsDesk 的权限模型（`MENU` + 单一授权真源 `ACCESS_GRANT`）：

```
MENU          (MENU_KEY PK, PARENT_KEY, TITLE_KEY, PATH, ICON, SORT_NO, ZONE, ENABLED)
ACCESS_GRANT  (ID PK, SUBJECT_TYPE, SUBJECT_ID, MENU_KEY, CAP, SOURCE, STATUS, REASON, EXPIRY_AT, ...)
              UNIQUE (SUBJECT_TYPE, SUBJECT_ID, MENU_KEY)
```

- `SUBJECT_TYPE`：`USER` / `GROUP` / `EVERYONE`（`SUBJECT_ID='*'` 表示通配）。
- `CAP`：`USE`（可用）/ `VIEW`（可见但需授权）/ `NONE`（隐藏或封禁）。
- 求值：`base = max(EVERYONE, 所有 GROUP)`；个人 `NONE` 压过一切，否则 `level = max(base, 个人)`；可见菜单的祖先至少为 `VIEW`。
- 未配置任何授权时回退到“按服务器能力全开”，配置后以授权表为准。
- 管理台提供授权维护；申请/审批流程作为后续阶段。

### 申请与审批（已实现）

- 用户端：`GET /api/v1/user/access/catalog`（可申请菜单）、`POST /api/v1/user/access/requests`、`GET /api/v1/user/access/requests`（我的申请）。
- 用户端：`GET /api/v1/user/access/granted`（有个人授权的菜单）、`POST /api/v1/user/access/requests/{id}/cancel`（撤回待审批申请）。
- 用户提交的申请（授权或取消）都只作用于**个人**（`SUBJECT_TYPE=USER`，`SOURCE=SELF`），不会修改组授权；组/全员授权由管理员在管理台维护。
- 取消申请只针对个人授权；管理员批准后直接撤销该个人授权（不写 `NONE`、不设过期时间），不批准则拒绝。
- 管理端：`GET /api/v1/admin/access/requests`（待审批）、`POST .../requests/{id}/approve|reject`。
- 批准时写入 `ACCESS_GRANT(SOURCE=SELF, CAP=USE)`；被个人 `NONE` 封禁的菜单不可申请。
- 申请单存于控制库表 `ACCESS_REQUEST`。

## 6. API 契约（ibmirestapi 新增）

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/v1/user/auth/login` | `{serverId, username, password}` → 用户 JWT |
| GET | `/api/v1/user/auth/me` | 当前用户、服务器、scope、过期时间 |
| GET | `/api/v1/user/menus` | 当前服务器下该用户的菜单树 |
| POST | `/api/v1/user/auth/password` | `{currentPassword?, newPassword, confirmPassword}`：当前密码选填 |
| GET | `/api/v1/servers/{serverId}/calendar?from&to` | 已同步的日历数据 |
| POST | `/api/v1/servers/{serverId}/calendar/sync` | 按规则写入日历（工作日/周末/节假日/农历），幂等替换范围 |

登录页服务器列表复用公开接口（`GET /api/v1/admin/auth/servers`，后续可改名为 `/api/v1/public/servers`）。

## 7. BFF 契约（portal-backend）

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/portal/session/login` | 登录，写 Cookie，返回用户信息 + 菜单 |
| POST | `/portal/session/logout` | 清除 Cookie |
| GET | `/portal/session/me` | 当前会话 |
| GET | `/portal/menus` | 菜单树 |
| GET | `/portal/servers/{serverId}/ibmi/libraries` | 代理 |
| GET | `/portal/servers/{serverId}/ibmi/{lib}/tables` | 代理 |
| GET | `/portal/servers/{serverId}/{lib}/{table}` | 代理（分页） |
| GET | `/portal/servers/{serverId}/orders` | 代理 |
| GET | `/portal/servers/{serverId}/customers` | 代理 |
| POST | `/portal/password` | 本人改密 |

## 8. 前端页面

| 路由 | 页面 |
|---|---|
| `/login` | 服务器下拉、用户名、密码、中英文切换 |
| `/` | 布局 + 首页（当前服务器、用户、可用模块） |
| `/data` | 数据浏览（库 → 表） |
| `/query` | 通用查询 |
| `/orders` | 订单 |
| `/customers` | 客户 |
| `/password` | 修改本人密码 |
| `/403` | 无权限 |

布局沿用 `WEB_UI_REFERENCE.md` 的体系：可折叠侧栏、面包屑、顶栏（主题色、明暗、语言、全屏、用户信息/退出）。

## 9. 技术栈

- 后端：Spring Boot 2.7.18 / Java 11（与 API 一致，便于以后部署到 IBM i）。
- 前端：Vue 3 + Vite + Element Plus + Pinia + Vue Router + vue-i18n。
- 样式/i18n/门禁：与 `ibmirestapi/web`、`ibmiops-frontend` 同一套 `--app-*` 变量和命名空间约定。

## 10. 分阶段

| 阶段 | 内容 |
|---|---|
| P0 | API 用户登录/菜单/本人改密；BFF 会话代理；前端登录 + 动态菜单 + 数据页 + 改密 |
| P1 | 用户/组 ACL（B 方案：读 IBM i 用户组） |
| P2 | C 方案：MENU/USER_MENU/GROUP_MENU 表 + 管理台授权页 |
| P3 | 申请/审批、通知、写操作 |

## 11. 默认决策（可调整）

- 会话：httpOnly Cookie。
- 第一版只读。
- 菜单未授权时隐藏。
- 中英文都支持。
- 项目名 `ibmiportal`，端口 5175 / 8082。
