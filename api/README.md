# ibmirestapi

访问 IBM i 的多服务器 REST API 服务（纯后端）。

- 技术栈：Spring Boot 2.7.18 / Java 11 / MyBatis-Plus / jt400 / Spring Security (JWT)
- 设计文档：`../docs/PROJECT_PLAN.md`

## 运行

```powershell
mvn spring-boot:run
```

默认端口 `8080`，Swagger UI：`http://localhost:8080/swagger-ui/index.html`

## 测试

```powershell
mvn test
```

集成测试使用 H2（Db2 兼容模式）模拟 `US400CND` / `US400HKD`，不需要真实 IBM i。

## 获取 Token

```powershell
$token = (Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/v1/auth/token" `
  -ContentType "application/x-www-form-urlencoded" `
  -Body "grant_type=client_credentials&client_id=ibmiops&client_secret=change-me-iops&scope=ibmi.read orders.read customers.read").access_token
```

## 主要端点

| 端点 | 说明 | Scope |
|---|---|---|
| `POST /api/v1/auth/token` | 申请 JWT | - |
| `GET /api/v1/servers` | 服务器列表 | `ibmi.read` |
| `GET /api/v1/servers/{id}/ibmi/system` | 系统信息 | `ibmi.read` |
| `GET /api/v1/servers/{id}/ibmi/libraries` | 库列表 | `ibmi.read` |
| `GET /api/v1/servers/{id}/ibmi/{lib}/tables` | 表列表 | `ibmi.read` |
| `GET /api/v1/servers/{id}/{lib}/{table}` | 受控分页查询（白名单） | `ibmi.read` |
| `GET /api/v1/servers/{id}/orders` | 订单模块（CND） | `orders.read` |
| `GET /api/v1/servers/{id}/customers` | 客户模块（HKD） | `customers.read` |
| `GET /api/v1/admin/servers` | 服务器注册表（内存视图） | `ibmi.admin` |
| `POST /api/v1/admin/servers` | 新增服务器注册表项 | `ibmi.admin` |
| `PATCH /api/v1/admin/servers/{serverId}` | 修改服务器注册表项 | `ibmi.admin` |
| `DELETE /api/v1/admin/servers/{serverId}` | 删除服务器注册表项 | `ibmi.admin` |

### 服务器注册表写入

`POST/PATCH/DELETE /api/v1/admin/servers` 写入控制库的
`IBMI_SERVER` / `IBMI_SERVER_CAPABILITY` / `IBMI_SERVER_TABLE`，并记审计日志。
连接池只在启动时创建，因此响应总是包含 `restartRequired: true`，
需要重启应用后生效。`mock: true` 的服务器必须提供 `jdbcUrl`；真实服务器
至少提供 `host` 或 `jdbcUrl`。白名单表格式为 `LIB.TABLE`。

安全相关配置（固定 RSA 密钥、严格模式、HSTS、共享限流）见 `SECURITY.md`。

## 配置

见 `src/main/resources/application.yml`：

- `app.servers.*`：服务器注册表（`mock: true` 用 H2；真实 IBM i 设 `mock: false` 并配置 `host/username/password`）
- `app.security.clients`：调用方注册表（client_id / secret / scopes / servers）
- `app.security.jwt`：issuer / audience / ttl，可选 RSA 私钥公钥

`scope`：`ibmi.read`（查询）、`ibmi.write`（写）、`ibmi.admin`（管理）。

## 部署到 IBM i

- 目标运行环境：Java 11（IBM i 7.5，`5770-JV1`）
- 打包：`mvn package`，产物 `target/ibmirestapi-0.1.0-SNAPSHOT.jar`
- 放 IFS，用 job 级 `JAVA_HOME` 启动，例如：
  ```sh
  export JAVA_HOME=/QOpenSys/QIBM/ProdData/JavaVM/jdk11/64bit
  java -Xms256m -Xmx1g -jar /home/app/ibmirestapi.jar
  ```
- 本地开发可用 Java 17 编译（`java.version=11` 保证字节码兼容）。
