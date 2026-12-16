# 错误码目录

> 来源：`com.example.ibmirestapi.exception.ErrorCode`
> 错误响应：`{ "code": "...", "message": "...", "traceId": "..." }`

| code | HTTP | 含义 / 常见场景 |
|---|---|---|
| `INVALID_REQUEST` | 400 | 参数缺失、格式错误、畸形 JSON、资源不存在于业务校验、批量参数为空 |
| `INVALID_CLIENT` | 401 | 未知 client，或 client secret 错误 |
| `INVALID_SCOPE` | 403 | 申请了该 client 未被允许的 scope |
| `FORBIDDEN` | 403 | 方法级权限不足（`@PreAuthorize`） |
| `RESOURCE_NOT_FOUND` | 404 | 管理资源配置项不存在（如 jt400 白名单条目） |
| `SERVER_NOT_FOUND` | 404 | 服务器不存在、未注册或未配置连接 |
| `SERVER_FORBIDDEN` | 403 | 当前 client/用户无权访问该服务器（ACL） |
| `MODULE_NOT_ENABLED_ON_SERVER` | 404 | 目标服务器未声明该能力（如 US400HKD 没有 orders） |
| `TABLE_NOT_ALLOWED` | 400 | 查询的表不在服务器白名单 |
| `INVALID_CREDENTIALS` | 401 | IBM i 用户名/密码错误（不区分用户是否存在） |
| `PASSWORD_MISMATCH` | 400 | 两次输入的新密码不一致 |
| `PASSWORD_POLICY_VIOLATION` | 400 | IBM i 密码规则拒绝（长度、字符、与旧密码相同等） |
| `RESET_NOT_ALLOWED` | 403 | 无权重置密码、目标 profile 受保护、菜单被禁止申请等 |
| `TOO_MANY_ATTEMPTS` | 429 | 同一主体短时间失败次数过多（限流） |
| `IBM_I_ERROR` | 502 | IBM i / 数据库调用失败（连接、SQL、程序调用） |
| `INTERNAL_ERROR` | 500 | 未预期异常；响应不含堆栈，用 traceId 查日志 |

## 前端处理建议

- 401：清理会话并跳登录。
- 403：显示“无权限 / 需授权”，不重试。
- 404：区分“服务器不存在”和“模块不可用”。
- 429：提示稍后再试，不要自动重试。
- 5xx：显示 traceId，便于运维定位。
