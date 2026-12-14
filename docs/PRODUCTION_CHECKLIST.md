# 生产上线检查清单

> 配合 `application-prod.yml`（`--spring.profiles.active=prod`）使用。
> `app.security.strict=true` 时，配置不安全会直接拒绝启动。

## 配置

- [ ] 以 prod profile 启动：`--spring.profiles.active=prod`
- [ ] 固定 JWT RSA 密钥：`JWT_RSA_PRIVATE_KEY` / `JWT_RSA_PUBLIC_KEY`
- [ ] 所有 client secret 已改为 BCrypt 哈希（`$2a$...`）
- [ ] `app.auth.mock=false`，并删除 `ADMIN/123`、`QSECOFR/qsecofr-pass` 等测试账号
- [ ] 服务器全部 `mock=false`（通过控制库或外部配置提供真实 host/账号）
- [ ] 控制库：`CONTROL_DB_URL` 指向 Db2 for i，URL 带 `currentSchema=<LIB>`
- [ ] 审计库：`AUDIT_DB_URL` 指向 Db2 for i
- [ ] 控制库连接账号具备建表权限（`ControlSchemaService` 首次启动要建表）
- [ ] `SWAGGER_ENABLED=false`
- [ ] 仅在需要跨域时配置 `CORS_ALLOWED_ORIGINS`

## 部署

- [ ] Java 11 运行时（IBM i `5770-JV1`）
- [ ] HTTPS 终结（反向代理）并启用 HSTS
- [ ] 门户 `PORTAL_COOKIE_SECURE=true`
- [ ] 日志落 IFS 并配置轮转
- [ ] Service Commander 或子系统作业托管，开机自启
- [ ] 控制库/审计库已有备份作业

## 验证

- [ ] `/actuator/health` 为 `UP`
- [ ] 管理台 `ADMIN` 登录、权限页、改密
- [ ] 用户门户登录、菜单、数据查询
- [ ] Swagger 不可访问（生产）
- [ ] 审计日志有记录
