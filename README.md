# ibmirestapi

访问 IBM i（AS/400）的多服务器 REST API 平台，并附带 MCP 适配器，供普通程序与 AI 客户端调用。

## 结构

```
ibmirestapi/
├── api/        Spring Boot 2.7.18 / Java 11 的 REST API
├── mcp/        MCP 适配器（Node.js 22.17+）
├── docs/       设计、部署、MCP、GitHub 文档
└── web/        可选的管理/测试控制台（预留）
```

## 快速开始（mock 模式，无需 IBM i）

```powershell
cd api
mvn spring-boot:run
```

- Swagger UI：http://localhost:8080/swagger-ui/index.html
- 默认用 H2 模拟 `US400CND` / `US400HKD` 两台服务器

获取 Token：

```powershell
$t = (Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/v1/auth/token" `
  -ContentType "application/x-www-form-urlencoded" `
  -Body "grant_type=client_credentials&client_id=ibmiops&client_secret=change-me-iops&scope=ibmi.read orders.read customers.read").access_token
Invoke-RestMethod -Uri "http://localhost:8080/api/v1/servers" -Headers @{ Authorization = "Bearer $t" }
```

## MCP

```powershell
cd mcp
npm install
node src/index.js        # stdio，由 AI 客户端拉起
```

配置示例见 `docs/MCP.md`。

## 测试与 CI

```powershell
cd api;  mvn test
cd mcp;  node test/smoke.mjs    # 需要 API 在 8080 运行
```

GitHub Actions：`.github/workflows/ci.yml`（API `mvn test` + MCP `npm ci` 和语法检查）。

## 文档

- [设计方案](docs/PROJECT_PLAN.md)
- [部署指南](docs/DEPLOYMENT.md)
- [MCP 配置与 AI 调用](docs/MCP.md)
- [GitHub 建仓与推送](docs/GITHUB.md)
