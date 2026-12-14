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
