# API 压测（k6）

`api-load.js` 对 ibmirestapi 的核心读接口做分阶段压测，并校验 SLO 阈值：

| 指标 | 阈值 |
|---|---|
| `http_req_duration` | p95 < 1000ms |
| `http_req_failed` | rate < 5% |

覆盖的接口：

- `GET /api/v1/servers`
- `GET /api/v1/servers/US400CND/orders?size=20`
- `GET /api/v1/admin/audit?size=20`（可选，需 admin token）

## 1. 安装 k6

k6 是独立二进制，不需要 Node.js。

```powershell
# Windows（任选其一）
winget install k6.k6
choco install k6
scoop install k6

# macOS
brew install k6

# Linux（Debian/Ubuntu）
sudo gpg -k
sudo gpg --no-default-keyring --keyring /usr/share/keyrings/k6-archive-keyring.gpg \
  --keyserver hkp://keyserver.ubuntu.com:80 --recv-keys C5AD17C747E3415A3642D57D77C6C491D6AC1D69
echo "deb [signed-by=/usr/share/keyrings/k6-archive-keyring.gpg] https://dl.k6.io/deb stable main" \
  | sudo tee /etc/apt/sources.list.d/k6.list
sudo apt-get update && sudo apt-get install k6
```

也可以用 Docker：`docker run --rm -i grafana/k6 run - < scripts/loadtest/api-load.js`。

## 2. 运行

先启动 API（本地默认 `http://localhost:8080`），然后：

```powershell
$env:BASE_URL = 'http://localhost:8080'
$env:CLIENT_ID = 'ibmiops'
$env:CLIENT_SECRET = 'change-me-iops'   # 仅本地开发默认值，其他环境用真实密钥
k6 run scripts/loadtest/api-load.js
```

环境变量：

| 变量 | 默认值 | 说明 |
|---|---|---|
| `BASE_URL` | `http://localhost:8080` | API 地址 |
| `CLIENT_ID` | `ibmiops` | OAuth client id |
| `CLIENT_SECRET` | `change-me-iops` | OAuth client secret |
| `ADMIN_TOKEN` | 空 | 可选；带 `ibmi.admin` 权限的 Bearer token，设置后才会跑 admin 审计场景 |

`setup()` 会用 `client_credentials` 调 `POST /api/v1/auth/token` 拿 token；拿不到 token 会直接报错退出。

admin 审计场景默认不跑。需要时先用 admin 账号登录取得 token（本地开发可用 `application.yml` 里的测试账号）：

```powershell
$env:ADMIN_TOKEN = (Invoke-RestMethod -Method Post `
  -Uri 'http://localhost:8080/api/v1/user/auth/login' `
  -ContentType 'application/json' `
  -Body '{"username":"ADMIN","password":"123"}').accessToken
k6 run scripts/loadtest/api-load.js
```

> 不要对生产环境直接压测。先在测试/预发环境跑，确认数据量和连接池配置接近生产。

## 3. 看结果

k6 结束时打印汇总，关键几行：

- `http_req_duration`：`p(95)` 是否低于 1000ms；
- `http_req_failed`：失败率是否低于 5%；
- `checks`：各接口是否返回 200（失败的 check 不一定计入 `http_req_failed`，两者都要看）；
- 按 `name` tag 分组的指标可以看到哪个接口最慢。

阈值不达标时 k6 以非 0 退出码结束，适合放进 CI 作为性能回归。

常用参数：

```powershell
k6 run --vus 20 --duration 2m scripts/loadtest/api-load.js   # 临时覆盖场景
k6 run --summary-export result.json scripts/loadtest/api-load.js  # 导出汇总
```

## 4. 结合慢查询日志

应用里慢查询由 `app.query.slow-threshold-ms` 控制：SQL 执行时间超过该阈值时写一条 warn 日志（含耗时、SQL、参数）。

1. 在 `application.yml` 或环境变量里调低阈值（Spring 宽松绑定）：

   ```yaml
   app:
     query:
       slow-threshold-ms: 500
   ```

   ```powershell
   $env:APP_QUERY_SLOW_THRESHOLD_MS = '500'
   ```

2. 重启 API，然后跑 k6：

   ```powershell
   k6 run scripts/loadtest/api-load.js
   ```

3. 在压测时间窗内检索日志（`app.out.log` / `logs/` 下的应用日志）：

   ```powershell
   Select-String -Path app.out.log -Pattern 'slow|Slow query|SLOW' -Context 0,2
   ```

4. 对照分析：
   - k6 的 p95 峰值时间点 ≈ 慢查询日志的时间点，说明瓶颈在 SQL；
   - 同一条 SQL 反复出现，优先看索引、分页（`OFFSET/FETCH`）、是否有全表扫描；
   - 慢查询很少但 p95 仍高，则怀疑连接池排队、外部 IBM i 调用或 GC，可结合 `/actuator/prometheus` 的延迟、连接池指标一起看。

阈值建议：本地先用 500ms 观察，测试环境可设 1000ms 减少噪音；稳定后再收紧。
