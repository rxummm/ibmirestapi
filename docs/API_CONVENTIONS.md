# API 约定

> 日期：2026-12-14
> 适用：`ibmirestapi` REST API

## 1. 统一响应信封

除下文列出的例外，所有 JSON 接口返回：

```json
{ "code": "OK", "message": "success", "data": {}, "traceId": "..." }
```

- `code`：成功为 `OK`，失败为错误码（见 `ERROR_CODES.md`）。
- `traceId`：与响应头 `X-Trace-Id` 和日志中的 MDC 一致，便于排查。

## 2. 统一异常

- 业务代码抛 `ApiException(ErrorCode, message)`。
- `GlobalExceptionHandler` 统一转换：
  | 来源 | HTTP | code |
  |---|---|---|
  | `ApiException` | 枚举定义 | 枚举 code |
  | `AccessDeniedException`（@PreAuthorize） | 403 | `FORBIDDEN` |
  | 校验 / 参数类型 / 畸形 JSON | 400 | `INVALID_REQUEST` |
  | 其他未捕获异常 | 500 | `INTERNAL_ERROR`（不泄露堆栈，只返回 traceId） |

## 3. 不套信封的接口（有意为之）

| 接口 | 响应 | 原因 |
|---|---|---|
| `POST /api/v1/auth/token` | OAuth2 标准 `{access_token,token_type,expires_in,scope}` | 保持标准，便于第三方客户端 |
| `POST /api/v1/admin/auth/login`、`/api/v1/user/auth/login` | 登录 DTO（含 token） | 与 OAuth 风格一致 |
| Excel 导出/导入、审计 CSV 导出 | 文件流 | 二进制/文本附件 |
| `/actuator/**` | 框架标准 | 运维接口 |

文件接口失败时仍由异常处理器返回 JSON 信封和正确的 HTTP 状态码。

## 4. 分页

统一结构（0 起始）：

```json
{ "content": [], "page": 0, "size": 20, "totalElements": 0 }
```

- `size` 上限 100。
- 适用于订单、客户、审计、通知；通用查询额外返回 `columns` / `rows`。
- keyset 游标分页（订单）：`{content,size,hasMore,nextCursor}`，用 `afterOrderId` 续查。

## 5. 版本与路径

- 前缀 `/api/v1`。
- 路径中的服务器：`/api/v1/servers/{serverId}/...`。
- 标识符（库名、表名、菜单 key 等）一律白名单或存在性校验，值参数全部参数绑定。

## 6. 运行时设置（APP_SETTING）

平台策略（限流、冷却、告警阈值、慢查询阈值、审计保留等）可在运行时通过控制库覆盖，`application.yml` 保留为默认值和兜底。

- 存储：控制库 `APP_SETTING`；`SETTING_KEY` 为主键，`VALUE_TYPE` 为 `int` / `long` / `double` / `boolean` / `duration` / `string`。
- 生效：`SettingService` 缓存 30 秒；管理端写入/删除后立即失效。多节点部署时其他节点最多延迟 30 秒。
- 回退：控制库不可用、键不存在或值无法解析时使用 yml/Properties 值；解析失败只记 WARN，不影响请求。
- 边界：`0` 是有效值，例如 `audit.retention-days=0` 表示不清理、`rate-limit.requests-per-minute=0` 表示关闭限流。

管理接口（仅 `SCOPE_ibmi.admin`）：

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/v1/admin/settings` | 全部设置：`key`、`value`、`type`、`description`、`updatedBy`、`updatedAt` |
| PUT | `/api/v1/admin/settings/{key}` | body `{ "value": "..." }`；按类型校验后 upsert，并审计旧值/新值 |
| DELETE | `/api/v1/admin/settings/{key}` | 删除覆盖行，回到默认；未知 key 返回 404 `RESOURCE_NOT_FOUND` |

错误：类型不匹配、缺少 value 或超长返回 400 `INVALID_REQUEST`；非管理员返回 403 `FORBIDDEN`。写入审计事件为 `APP_SETTING_UPDATE` / `APP_SETTING_DELETE`，详情包含 `admin`、`key`、`old`、`new`。
