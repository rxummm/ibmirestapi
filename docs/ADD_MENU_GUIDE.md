# 新增菜单指南

> 日期：2026-12-14
> 示例：本文以本项目已实现的“日历管理”为例，说明从菜单数据到页面、API、授权需要做的全部动作。
> 参考项目：`D:\vueprojects\iOpsDesk`（MENU_PERMISSION + ACCESS_GRANT + 动态菜单）

## 1. 总体流程

```
[1] 菜单数据 (MENU)  ──┐
[2] 授权数据 (ACCESS_GRANT) ──>  /api/v1/user/menus  ──> 前端侧边栏/路由
[3] 后端能力与 API            ──>  BFF 代理            ──> 页面调用
[4] 前端路由与页面 (Vue)      ──>  i18n
[5] 验证（测试 + 构建 + 手动）
```

新增菜单不是只写一个 Vue 页面：菜单由数据驱动，页面能否显示还取决于**授权**和**服务器能力**。

## 2. 示例：日历管理

### 2.1 菜单数据（MENU）

运行时可通过管理台“菜单管理”页维护，也可以在启动种子中预置（`ControlSchemaService.seedDefaultMenus`）：

```sql
INSERT INTO MENU (MENU_KEY, PARENT_KEY, TITLE_KEY, PATH, ICON, SORT_NO, ZONE, ENABLED)
VALUES ('calendar.manage', NULL, 'menu.calendar', '/calendar', 'Calendar', 60, 'WORK', 'Y');
```

| 字段 | 说明 |
|---|---|
| `MENU_KEY` | 唯一标识，同时也是授权表引用的键 |
| `TITLE_KEY` | i18n key（不是中文文本），前端用 `t()` 翻译 |
| `PATH` | 前端路由路径，必须与 Vue 路由一致 |
| `ICON` | Element Plus 图标名 |
| `ZONE` | `WORK`（可申请）/ `OPS`（仅管理员）等 |

### 2.2 授权（ACCESS_GRANT）

用户能否看到菜单由授权决定（三值：`USE` / `VIEW` / `NONE`）：

```sql
-- 组默认可用
INSERT INTO ACCESS_GRANT (ID, SUBJECT_TYPE, SUBJECT_ID, MENU_KEY, CAP, SOURCE, STATUS)
VALUES ('g-calendar-group', 'GROUP', 'GRPUSER', 'calendar.manage', 'USE', 'BASELINE', 'ACTIVE');

-- 所有人可见但需申请
INSERT INTO ACCESS_GRANT (ID, SUBJECT_TYPE, SUBJECT_ID, MENU_KEY, CAP, SOURCE, STATUS)
VALUES ('g-calendar-view', 'EVERYONE', '*', 'calendar.manage', 'VIEW', 'BASELINE', 'ACTIVE');
```

- 管理台 `/admin/access`：维护授权（支持批量）。
- 用户门户 `/access`：用户对 `VIEW` 或未授权菜单提交申请。
- 管理台 `/admin/access-requests`：审批（批准后写 `SOURCE=SELF, CAP=USE`）。
- 若配置了审批人名单，只有名单内管理员能审批。

### 2.3 后端能力与 API

1. **服务器能力**（`app.servers.<SERVER>.capabilities` 或控制库 `IBMI_SERVER_CAPABILITY`）增加 `calendar`。
2. **Scope**：
   - client 注册（`app.security.clients` 或 `API_CLIENT_SCOPE`）增加 `calendar.read/calendar.write`；
   - 用户登录（`UserAuthService`）在该服务器具备能力时授予 `calendar.read`，`write-groups` 组成员再授予 `calendar.write`。
3. **模块代码**（`module/calendar/`）：
   - `CalendarEntry`（`@TableName("ORDERLIB.CALENDAR")`）
   - `CalendarMapper extends BaseMapper`
   - `CalendarController`（`@RequiresCapability("calendar")` + `@PreAuthorize`）
4. **IBM i 对象**：目标库里的物理文件（本项目 mock 用 `mock/US400CND.sql` 建表）。
5. **表白名单**：若通过通用查询访问，加入 `allowed-tables`。
6. **测试**：`CalendarSyncIntegrationTest` 覆盖同步规则、幂等、事件保留、写权限。

### 2.4 BFF 代理（ibmiportal/portal-backend）

浏览器不能直接拿 IBM i 凭据，需要代理：

```java
@GetMapping("/calendar")        // /portal/servers/{serverId}/calendar
@PostMapping("/calendar/sync")   // /portal/servers/{serverId}/calendar/sync
@PostMapping("/calendar/event")  // /portal/servers/{serverId}/calendar/event
```

统一从 Cookie 取用户 token，转发为 `Authorization: Bearer ...`。

### 2.5 前端（portal-frontend）

1. **路由**（`src/router/index.js`）：
   ```js
   {
     path: 'calendar',
     name: 'calendar',
     component: () => import('../views/CalendarView.vue'),
     meta: {
       titleKey: 'menu.calendar',
       menuPath: '/calendar',
       cached: true,
       icon: 'Calendar',
     },
   }
   ```
   - `menuPath`：路由守卫据此检查菜单 level（无权限跳 `/403`）。
   - `name` 必须与页面 `defineOptions({ name })` 一致，keep-alive 才生效。
2. **页面**：`src/views/CalendarView.vue`，用 `menu.levelOf('/calendar')` 处理“不可用/需授权”。
3. **API 封装**：`src/api/calendar.js`。
4. **i18n**：`menu.calendar` 以及页面文案 `calendar.*` 中英文都要加（其他前端若也显示该菜单，同样要加 `menu.*`）。

### 2.6 验证

```powershell
# 后端
cd D:\AS400\ibmirestapi\api; mvn -B test
# BFF
cd D:\AS400\ibmiportal\portal-backend; mvn -B test
# 前端
cd D:\AS400\ibmiportal\portal-frontend; npm run check; npm run build
```

手动：登录 → 菜单出现 → 页面可用 → 无授权时显示“需授权” → 申请 → 管理台批准 → 刷新后可用。

## 3. 检查清单

- [ ] `MENU` 行：`MENU_KEY / TITLE_KEY / PATH / ICON / SORT_NO / ZONE`
- [ ] 前端路由：`path` 与 `PATH` 一致，`name` 与组件名一致，`menuPath`、`cached`、`icon`
- [ ] i18n：`menu.<key>` 与页面文案，中英文齐全
- [ ] 页面权限兜底：不可用 / 需授权 / 403
- [ ] 后端能力与 scope：`capabilities`、`*.read/*.write`
- [ ] API 模块 + 表白名单 + IBM i 对象
- [ ] BFF 代理（若门户使用）
- [ ] `ACCESS_GRANT` 基线（EVERYONE/GROUP/USER）
- [ ] 测试：API 集成、BFF、前端 check/build
- [ ] 文档与 `FEATURE_GAP.md` 更新
