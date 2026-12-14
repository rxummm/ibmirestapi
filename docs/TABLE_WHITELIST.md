# 表白名单（allowed-tables）设计

> 日期：2026-12-14
> 适用：`ibmirestapi`（通用表查询）

## 1. 设计

每个 IBM i 服务器维护一份可查询表清单，元素格式固定为 `LIB.TABLE`（大写），逐表精确匹配，不支持通配符。

```yaml
app:
  servers:
    US400CND:
      allowed-tables: [ORDERLIB.ORDERS]
```

对应 `ServerProperties.ServerDef.allowedTables`。

### 生效点

| 位置 | 作用 |
|---|---|
| `GenericQueryService.query()` | 执行前校验 `lib.table` 是否在白名单；不在返回 400 `TABLE_NOT_ALLOWED`。表名/列名是 SQL 标识符，无法参数绑定，白名单是唯一防线 |
| `CoreController.tables()` | 表列表接口只返回白名单内的表，避免“列出来但点了报错” |
| `ServerAdminService` | 服务器 CRUD 时校验格式：`LIB.TABLE`，库名 ≤ 20、表名 ≤ 40 |

### 边界

- 只管**通用查询** `/api/v1/servers/{serverId}/{lib}/{table}`。
- 订单、客户、日历等**专用模块**使用代码中固定的表名，不走该白名单。
- 所有值参数仍使用 `PreparedStatement` / MyBatis `#{}` 绑定。

## 2. 维护位置

两处来源，**控制库优先**：

1. **`application.yml`（默认/引导）**：`app.servers.<SERVER>.allowed-tables`。
2. **控制库 `IBMI_SERVER_TABLE`（生产用）**：
   ```sql
   SELECT SERVER_ID, LIBRARY_NAME, TABLE_NAME FROM IBMI_SERVER_TABLE;
   ```
   - `ControlRepository` 启动时加载；
   - 一旦 `IBMI_SERVER` 表有数据，控制库即为权威来源，yml 中的服务器配置整体被忽略；
   - 维护入口：管理台“服务器”页面的 `allowedTables` → `POST/PATCH /api/v1/admin/servers`。

### 当前 mock 配置

| 服务器 | 白名单 |
|---|---|
| US400CND | `ORDERLIB.ORDERS` |
| US400HKD | `CUSTLIB.CUSTOMERS` |
| US400CN | `CNLIB.TEST_DATA` |
| US400HK | `HKLIB.TEST_DATA` |

## 3. 正式部署到 IBM i

沿用同一机制，但以控制库为准：

- 在 IBM i 上准备控制库（如 `IBMIADMIN`），`app.audit.jdbc-url` 指向它；
- `IBMI_SERVER`、`IBMI_SERVER_TABLE` 等表位于其中；
- 管理员通过 5174 管理台维护；
- yml 只作为首次引导或应急回退。

限制：注册表与连接池在**启动时加载**，通过接口修改后返回 `restartRequired: true`，需重启 API 生效。

## 4. 约定与建议

1. 生产环境控制库是唯一来源，yml 只留引导配置。
2. 白名单变更写审计（`SERVER_UPDATE`）。
3. 保持精确匹配，不增加 `*` 或库级通配。
4. 增加受控的“重新加载”能力，避免每次变更都重启。
5. 新增业务表时：确认 IBM i 对象存在 → 加入白名单 → 授权给对应服务器账号（只读优先）。
