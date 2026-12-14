# 安全配置

本文档说明生产环境的安全相关配置：JWT 密钥、调用方密钥、严格启动检查、
安全响应头和共享登录限流。

## 1. 固定的 JWT RSA 密钥

未配置密钥时应用会在启动时随机生成 2048 位 RSA 密钥对。这样虽然能运行，
但**每次重启后旧 token 全部失效**，多节点之间也无法互相验证 token。
生产环境必须配置固定密钥。

生成密钥对（OpenSSL）：

```sh
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out jwt-private.pem
openssl rsa -pubout -in jwt-private.pem -out jwt-public.pem
```

配置（`application.yml` 已提供占位符）：

```yaml
app:
  security:
    jwt:
      rsa-private-key: ${JWT_RSA_PRIVATE_KEY:}
      rsa-public-key: ${JWT_RSA_PUBLIC_KEY:}
```

启动时通过环境变量注入 PEM 内容（PowerShell 示例）：

```powershell
$env:JWT_RSA_PRIVATE_KEY = Get-Content -Raw .\jwt-private.pem
$env:JWT_RSA_PUBLIC_KEY  = Get-Content -Raw .\jwt-public.pem
```

`rsa-private-key` 使用 PKCS#8 PEM（`BEGIN PRIVATE KEY`），`rsa-public-key`
使用 X.509 PEM（`BEGIN PUBLIC KEY`）。私钥只放在运行环境/密钥管理系统中，
不要提交到代码库。

## 2. 调用方 client secret

`app.security.clients[*].secret` 在 `application.yml` 中只是开发默认值
（`change-me-*`）。生产环境请通过环境变量提供强随机密钥：

```sh
IBMI_CLIENT_IOPS_SECRET=...
IBMI_CLIENT_AI_SECRET=...
IBMI_CLIENT_CND_SECRET=...
```

通过管理接口写入控制库的 client 只保存 BCrypt 哈希，明文仅在创建/轮换时返回一次。

## 3. 严格启动检查

启动时会检查：

- client secret 是否为空、明文或默认占位值；
- JWT RSA 公私钥是否都已配置。

发现问题时打印 `SECURITY WARNING`。设置 `app.security.strict=true`
（环境变量 `APP_SECURITY_STRICT=true`）后，存在上述问题时应用**拒绝启动**。
建议生产环境开启。默认值为 `false`，便于本地开发和测试。

## 4. 安全响应头

`SecurityConfig` 默认启用：

- `Strict-Transport-Security`（HSTS，仅当请求本身是 HTTPS 时发送，含子域名，一年）；
- `X-Content-Type-Options: nosniff`；
- `X-Frame-Options: DENY`。

反向代理终止 TLS 时，请确保转发到应用的请求被标记为 HTTPS
（例如 `server.forward-headers-strategy=FRAMEWORK`），否则 HSTS 不会发送。

## 5. 共享登录限流

失败次数记录在控制库表 `LOGIN_ATTEMPT (ID, SUBJECT, ATTEMPT_TIME)`：
同一 subject 在 5 分钟内失败 5 次后拒绝继续尝试。多节点共享同一控制库时
限流一致；控制库不可用时自动回退到进程内实现。

## 6. Actuator

只暴露 `health,info,metrics,prometheus`。`/actuator/health` 无需认证，
其余端点需要认证（JWT）。
