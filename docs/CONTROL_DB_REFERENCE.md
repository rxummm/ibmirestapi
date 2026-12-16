# 控制库表参考（含示例数据）

> 日期：2026-12-15
> 控制库：`app.control.jdbc-url`（生产建议 Db2 for i 库，如 `IBMIADMIN`，JDBC URL 带 `currentSchema`）
> 审计库：`app.audit.jdbc-url`（`AUDIT_LOG` 由 `AuditService` 自动创建）
> 迁移：`ControlSchemaService` 启动时按版本执行 `db/control/V*.sql`，版本记录在 `SCHEMA_VERSION`。
> 约定：对象名大写；`CHAR(1)` 表示布尔（`Y`/`N`）；时间用 `TIMESTAMP`。

示例数据仅用于演示，用户名/库名/服务器名请按实际环境替换。

## 1. 服务器注册表

### IBMI_SERVER
每台 IBM i 一行。注意：**这张表没有账号/密码列**，连接凭证来自 `application.yml` 或环境变量（见 `DEPLOYMENT.md`）。

| 列 | 说明 |
|---|---|
| SERVER_ID | 服务器标识（≤20，大写） |
| DESCRIPTION | 描述 |
| HOST | IBM i 主机名/IP |
| PORT | 保留，当前代码未使用 |
| DEFAULT_LIBRARY | 默认库 |
| MOCK | `Y` 时使用 H2（需 JDBC_URL） |
| POOL_SIZE | 连接池大小 |
| JDBC_URL | 完整 JDBC URL（mock 必填；真实服务器可空） |
| ENABLED | `N` 时忽略 |

```sql
INSERT INTO IBMI_SERVER (SERVER_ID, DESCRIPTION, HOST, PORT, DEFAULT_LIBRARY, MOCK, POOL_SIZE, JDBC_URL, ENABLED, CREATED_AT, UPDATED_AT) VALUES
 ('US400CND', 'IBM i CND', '10.0.0.11', 8471, 'ORDERLIB', 'N', 5, NULL, 'Y', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
 ('US400HKD', 'IBM i HKD', '10.0.0.12', 8471, 'CUSTLIB',  'N', 5, NULL, 'Y', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
 ('US400CN',  'IBM i CN',  '10.0.0.21', 8471, 'CNLIB',    'N', 5, NULL, 'Y', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
 ('US400HK',  'IBM i HK',  '10.0.0.22', 8471, 'HKLIB',    'N', 5, NULL, 'Y', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);
```

### IBMI_SERVER_CAPABILITY
服务器具备的模块能力，决定订单/客户/日历等接口是否可用。

```sql
INSERT INTO IBMI_SERVER_CAPABILITY (SERVER_ID, CAPABILITY) VALUES
 ('US400CND', 'core'), ('US400CND', 'orders'), ('US400CND', 'calendar'),
 ('US400HKD', 'core'), ('US400HKD', 'customers'),
 ('US400CN', 'core'), ('US400HK', 'core');
```

### IBMI_SERVER_TABLE
通用查询允许访问的表（白名单）。

```sql
INSERT INTO IBMI_SERVER_TABLE (SERVER_ID, LIBRARY_NAME, TABLE_NAME) VALUES
 ('US400CND', 'ORDERLIB', 'ORDERS'),
 ('US400CND', 'ORDERLIB', 'CALENDAR'),
 ('US400HKD', 'CUSTLIB', 'CUSTOMERS');
```

## 2. 调用方（client）

### API_CLIENT
调用 API 的客户端（程序或 AI）。`SECRET_HASH` 存 BCrypt 哈希。

```sql
INSERT INTO API_CLIENT (CLIENT_ID, SECRET_HASH, ENABLED, CREATED_AT, UPDATED_AT) VALUES
 ('ibmiops', '$2a$10$exampleHashForIops...', 'Y', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
 ('ai-agent', '$2a$10$exampleHashForAi...', 'Y', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
 ('cnd-only', '$2a$10$exampleHashForCnd...', 'Y', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);
```

### API_CLIENT_SCOPE
每个 client 允许申请的 scope。

```sql
INSERT INTO API_CLIENT_SCOPE (CLIENT_ID, SCOPE_NAME) VALUES
 ('ibmiops', 'ibmi.read'), ('ibmiops', 'orders.read'), ('ibmiops', 'orders.write'),
 ('ai-agent', 'ibmi.read'),
 ('cnd-only', 'ibmi.read');
```

### API_CLIENT_SERVER
每个 client 可访问的服务器（ACL）。

```sql
INSERT INTO API_CLIENT_SERVER (CLIENT_ID, SERVER_ID) VALUES
 ('ibmiops', 'US400CND'), ('ibmiops', 'US400HKD'),
 ('ai-agent', 'US400CND'), ('ai-agent', 'US400HKD'),
 ('cnd-only', 'US400CND');
```

## 3. 菜单与授权

### MENU
菜单与按钮权限。`MENU_TYPE`: `MENU`（导航）| `ACTION`（按钮）。`ZONE`: `PUBLIC` | `WORK`（`OPS` 保留）。`REQUIRES_WRITE_GROUP` 为 `Y` 时需写权限组。

```sql
INSERT INTO MENU (MENU_KEY, PARENT_KEY, TITLE_KEY, PATH, ICON, SORT_NO, ZONE, ENABLED, MENU_TYPE, REQUIRES_WRITE_GROUP) VALUES
 ('core.home',      NULL,          'menu.home',     '/',        'Home',    10, 'WORK', 'Y', 'MENU',   'N'),
 ('orders.list',    NULL,          'menu.orders',   '/orders',  'Tickets', 40, 'WORK', 'Y', 'MENU',   'N'),
 ('orders.delete',  'orders.list', 'orders.action.delete', NULL, 'Delete', 42, 'WORK', 'Y', 'ACTION', 'Y'),
 ('calendar.manage',NULL,          'menu.calendar', '/calendar','Calendar',60, 'WORK', 'Y', 'MENU',   'N');
```

### ACCESS_GRANT
唯一授权来源。`SUBJECT_TYPE`: `USER` / `GROUP` / `EVERYONE`；`CAP`: `USE` / `VIEW` / `NONE`；`SERVER_ID` 仅对 ACTION 生效（`''` = 全部服务器）。

```sql
INSERT INTO ACCESS_GRANT (ID, SUBJECT_TYPE, SUBJECT_ID, MENU_KEY, SERVER_ID, CAP, SOURCE, STATUS, REASON, EXPIRY_AT, CREATED_AT, UPDATED_AT) VALUES
 ('g-001', 'EVERYONE', '*',      'core.home',     '', 'USE',  'BASELINE', 'ACTIVE', 'baseline', NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
 ('g-002', 'GROUP',    'GRPUSER','orders.list',   '', 'USE',  'BASELINE', 'ACTIVE', 'group default', NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
 ('g-003', 'USER',     'USER1',  'orders.delete', 'US400CND', 'USE', 'SELF', 'ACTIVE', 'approved request', NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
 ('g-004', 'USER',     'USER1',  'core.data',     '', 'NONE', 'ADMIN',  'ACTIVE', 'temporarily revoked', NULL, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);
```

### ACCESS_REQUEST
权限申请单。`REQUEST_TYPE`: `GRANT` / `REVOKE`；`STATUS`: `PENDING` / `APPROVED` / `REJECTED` / `CANCELLED`。

```sql
INSERT INTO ACCESS_REQUEST (ID, USERNAME, SERVER_ID, MENU_KEY, REASON, REQUEST_TYPE, STATUS, APPROVER, APPROVE_NOTE, GRANT_ID, CREATED_AT, DECIDED_AT) VALUES
 ('r-001', 'USER1', 'US400CND', 'orders.delete', '岗位需要删除订单', 'GRANT',  'PENDING',  NULL,    NULL, NULL, CURRENT_TIMESTAMP, NULL),
 ('r-002', 'USER1', 'US400CND', 'core.query',    '不再使用',         'REVOKE', 'APPROVED', 'ADMIN', 'ok', 'g-005', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);
```

### ACCESS_APPROVER
审批人名单。`SCOPE_TYPE`: `ALL` / `ZONE` / `GROUP`。配置后只有命中者可审批。

```sql
INSERT INTO ACCESS_APPROVER (ID, SCOPE_TYPE, SCOPE_ID, USERNAME, ENABLED, REMARK, CREATED_AT) VALUES
 ('a-001', 'ALL',   '*',    'ITADMIN', 'Y', 'IT 兜底', CURRENT_TIMESTAMP),
 ('a-002', 'GROUP', 'GRPUSER','SALES_LEAD', 'Y', '业务审批', CURRENT_TIMESTAMP);
```

### NOTIFICATION
站内通知（审批结果、系统告警）。`READ_FLAG` 为 `N` 表示未读。

```sql
INSERT INTO NOTIFICATION (ID, USERNAME, TITLE, CONTENT, LINK, READ_FLAG, CREATED_AT) VALUES
 ('n-001', 'USER1', '权限申请已批准', 'orders.delete 已授权', '/access', 'N', CURRENT_TIMESTAMP);
```

## 4. 会话、限流与幂等

### LOGIN_ATTEMPT
登录失败记录，用于跨节点限流。

```sql
INSERT INTO LOGIN_ATTEMPT (ID, SUBJECT, ATTEMPT_TIME) VALUES
 ('la-001', 'USER1@US400CND', CURRENT_TIMESTAMP);
```

### ACCESS_EPOCH
单行权限纪元。授权/菜单变更后 +1，旧 token 的 `pepoch` 不一致即失效。

```sql
INSERT INTO ACCESS_EPOCH (ID, EPOCH) VALUES ('ACCESS', 42);
```

### IDEMPOTENCY_KEY
24 小时内同一 client + key 只处理一次。

```sql
INSERT INTO IDEMPOTENCY_KEY (CLIENT_ID, KEY_VALUE, METHOD, PATH, CREATED_AT, STATUS_CODE) VALUES
 ('ibmiops', '8f14e45f-ceea-467f-a1d0-4bd4f0e1f3a2', 'POST', '/api/v1/servers/US400CND/orders/batch-delete', CURRENT_TIMESTAMP, 200);
```

## 5. 用户偏好与 MFA

### USER_PREFERENCE
```sql
INSERT INTO USER_PREFERENCE (USERNAME, PREF_KEY, PREF_VALUE, UPDATED_AT) VALUES
 ('USER1', 'theme', 'dark', CURRENT_TIMESTAMP),
 ('USER1', 'locale', 'zh-CN', CURRENT_TIMESTAMP),
 ('USER1', 'tableDensity', 'compact', CURRENT_TIMESTAMP);
```

### USER_MFA
TOTP 密钥（Base32），`ENABLED='Y'` 时登录需要验证码。

```sql
INSERT INTO USER_MFA (USERNAME, SECRET, ENABLED, CREATED_AT) VALUES
 ('ADMIN', 'JBSWY3DPEHPK3PXP', 'N', CURRENT_TIMESTAMP);
```

## 6. 日历与版本

### HOLIDAY
法定节假日/调休（`DAY_TYPE`: `H`=节假日，`W`=调休上班）。

```sql
INSERT INTO HOLIDAY (HOL_DATE, NAME_ZH, NAME_EN, DAY_TYPE) VALUES
 ('2026-01-01', '元旦', 'New Year''s Day', 'H'),
 ('2026-02-15', '春节', 'Spring Festival', 'H'),
 ('2026-01-04', '调休上班', 'Make-up workday', 'W');
```

### SCHEMA_VERSION
控制库迁移版本，由应用自动维护。

```sql
INSERT INTO SCHEMA_VERSION (VERSION, APPLIED_AT, DESCRIPTION) VALUES
 (1, CURRENT_TIMESTAMP, 'baseline'),
 (2, CURRENT_TIMESTAMP, 'access request type and menu type'),
 (3, CURRENT_TIMESTAMP, 'holiday'),
 (4, CURRENT_TIMESTAMP, 'menu requires write group'),
 (5, CURRENT_TIMESTAMP, 'access grant server id');
```

## 7. 审计库

### AUDIT_LOG（`app.audit.jdbc-url`）
每个 `/api/v1/**` 请求一行，另含业务事件（授权、审批、client 管理等）。

| 列 | 说明 |
|---|---|
| ID | UUID |
| EVENT_TIME | 时间 |
| EVENT_TYPE | 如 `REQUEST`、`ACCESS_GRANT`、`CLIENT_CREATE` |
| CLIENT_ID / SERVER_ID | 调用方 / 服务器 |
| METHOD / URI / STATUS | HTTP 信息 |
| TRACE_ID | 与响应头 `X-Trace-Id` 一致 |
| DETAIL | 摘要（不含密码） |
| DURATION_MS | 耗时 |
| TOOL_NAME | MCP 工具名（如有） |

```sql
INSERT INTO AUDIT_LOG (ID, EVENT_TIME, EVENT_TYPE, CLIENT_ID, SERVER_ID, METHOD, URI, STATUS, TRACE_ID, DETAIL, DURATION_MS, TOOL_NAME) VALUES
 ('au-001', CURRENT_TIMESTAMP, 'REQUEST', 'ibmiops', 'US400CND', 'GET', '/api/v1/servers/US400CND/orders', 200, '3f9c1d2e', NULL, 23, NULL),
 ('au-002', CURRENT_TIMESTAMP, 'ACCESS_GRANT', 'ADMIN', NULL, 'POST', '/api/v1/admin/access/grants', 200, '9a1b2c3d', 'subject=USER:USER1 menu=orders.delete cap=USE', 12, NULL),
 ('au-003', CURRENT_TIMESTAMP, 'REQUEST', 'ai-agent', 'US400CND', 'POST', '/api/v1/...', 200, '7d8e9f0a', NULL, 88, 'query_table');
```

保留策略：`app.audit.retention-days`（0 = 不清理），定期任务会删除过期记录。
