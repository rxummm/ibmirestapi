# 监控与告警

API 通过 Micrometer 暴露 Prometheus 指标：`GET /actuator/prometheus`。

## 1. Prometheus 抓取

```yaml
# prometheus.yml
scrape_configs:
  - job_name: ibmirestapi
    metrics_path: /actuator/prometheus
    static_configs:
      - targets: ['ibmi-host:8080']   # 按实际地址修改

rule_files:
  - /etc/prometheus/rules/prometheus-alerts.yml

alerting:
  alertmanagers:
    - static_configs:
        - targets: ['localhost:9093']
```

## 2. 告警规则

`prometheus-alerts.yml` 包含：

| 告警 | 条件 | 级别 |
|---|---|---|
| `ApiTargetDown` | 2 分钟抓取失败 | critical |
| `ApiErrorRateHigh` | 5xx 占比 > 5%（5 分钟） | critical |
| `AuthFailureSpike` | 401/403 每秒 > 1 次 | warning |
| `ApiLatencyP95High` | P95 > 2s | warning |
| `HikariConnectionsPending` | 等待连接的请求 > 5 | warning |
| `JvmHeapHigh` | 堆使用率 > 90% | warning |

## 3. Alertmanager

`alertmanager.example.yml` 提供 webhook 与邮件两种接收方式，复制后修改地址与凭据。

## 4. 采集指标前缀说明

| 指标 | 来源 |
|---|---|
| `http_server_requests_seconds_*` | Spring MVC 请求 |
| `hikaricp_connections_*` | Hikari 连接池（业务/控制/审计） |
| `jvm_memory_*` | JVM |
| `up` | Prometheus 自身抓取结果 |

## 5. 没有 Prometheus 时的简化告警（已实现）

不引入 Prometheus/Alertmanager 也能得到最基本的错误率告警：API 内部定时读取
`AUDIT_LOG`，超过阈值时直接写入站内通知（`NOTIFICATION`）给管理员。

实现类：`com.example.ibmirestapi.monitoring.SimpleAlertService`，
阈值纯函数：`SimpleAlertEvaluator`。

配置（`app.monitoring.simple-alerts`，环境变量可覆盖）：

| 配置 | 默认值 | 说明 |
|---|---|---|
| `enabled` | `true` | 是否启用定时检查 |
| `window-minutes` | `5` | 统计最近多少分钟的审计记录 |
| `error-rate-threshold` | `0.05` | 5xx 占比阈值（严格大于才告警） |
| `min-requests` | `10` | 请求数不足时不判断比例 |
| `check-interval` | `60s` | 两次检查的间隔 |
| `dedup-minutes` | `10` | 同标题告警的去重时间 |

行为：

- 统计窗口内 `STATUS` 非空的请求数与 `STATUS >= 500` 的数量；
- 请求数 ≥ `min-requests` 且错误率 > `error-rate-threshold` 时触发；
- 向所有管理员写通知：管理员指 `ACCESS_GRANT` 中
  `SUBJECT_TYPE='USER'`、`CAP='USE'`、`MENU_KEY='*'`、`STATUS='ACTIVE'` 的主体；
- 通知标题为“API 错误率告警”，内容含窗口、请求数、5xx 数、错误率，链接 `/admin/audit`；
- `dedup-minutes` 内已有同标题通知时不重复写入。

示例：

```yaml
app:
  monitoring:
    simple-alerts:
      enabled: true
      window-minutes: 5
      error-rate-threshold: 0.05
      min-requests: 10
      check-interval: 60s
      dedup-minutes: 10
```
