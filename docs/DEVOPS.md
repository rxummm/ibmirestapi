# DevOps 概览

本文汇总三个仓库的 CI、发布、部署与备份。各项目的细节文档：

- 部署：`docs/DEPLOYMENT.md`
- IBM i 脚本：`api/deploy/ibmi/README.md`、`deploy/ibmi/README.md`
- GitHub 建仓：`docs/GITHUB.md`

## 1. 仓库与模块

| 仓库 | 模块 | 技术栈 |
|---|---|---|
| `ibmirestapi` | `api` / `web` / `mcp` | Spring Boot 2.7（Java 11）/ Vue 3 + Vite / Node.js |
| `ibmiops` | `ibmiops-backend` / `ibmiops-frontend` | Spring Boot（Java 11）/ Vue 3 + Vite |
| `ibmiportal` | `portal-backend` / `portal-frontend` | Spring Boot（Java 11）/ Vue 3 + Vite |

## 2. CI

### 2.1 ibmirestapi（`.github/workflows/ci.yml`）

触发：`push` 到 `main` / `master` / `develop`、所有 `pull_request`、手动 `workflow_dispatch`。

| Job | 步骤 | 产物 |
|---|---|---|
| `api` | JDK 11 → `mvn jacoco:prepare-agent test jacoco:report` → 覆盖率门槛 → CycloneDX SBOM | `api-surefire-reports`、`api-jacoco-report`、`api-sbom` |
| `mcp` | Node 22 → `npm ci` → `node --check` | - |
| `web` | Node 22 → `npm ci` → CycloneDX SBOM → `npm audit --audit-level=high`（不阻断）→ `npm run build` | `web-sbom`、`web-npm-audit` |

### 2.2 ibmiops（`.github/workflows/ci.yml`）

触发：同上。

| Job | 步骤 | 产物 |
|---|---|---|
| `backend` | JDK 11 → `mvn jacoco:prepare-agent test jacoco:report` → CycloneDX SBOM | `bff-surefire-reports`、`bff-jacoco-report`、`bff-sbom` |
| `frontend` | Node 22 → `npm ci` → CycloneDX SBOM → `npm audit --audit-level=high`（不阻断）→ `npm run build` | `frontend-sbom`、`frontend-npm-audit` |

说明：

- JaCoCo 用插件完整坐标执行，**不改 `pom.xml`**。
- `npm audit` 使用 `continue-on-error: true`，高危漏洞只告警；日志始终上传。
- surefire / 覆盖率报告用 `if: always()` 上传，测试失败时也能下载排查。

### 2.3 覆盖率门槛

`ibmirestapi` 的 API job 在 JaCoCo 报告之后增加了一步 `Enforce line coverage`：

- 用 python3 解析 `api/target/site/jacoco/jacoco.xml` 根节点的 `LINE` counter；
- 阈值由 `MIN_LINE_COVERAGE` 控制，默认 **50%**（可设为仓库/组织变量覆盖）；
- 低于阈值时打印实际覆盖率并以 `exit 1` 失败，报告缺失或没有 `LINE` counter 同样失败。

先用保守阈值，测试稳定后再逐步提高。本地复现：

```powershell
$env:MIN_LINE_COVERAGE = '50'
python -c "import xml.etree.ElementTree as ET; r=ET.parse('api/target/site/jacoco/jacoco.xml').getroot(); c=[c for c in r.findall('counter') if c.get('type')=='LINE'][0]; cov=int(c.get('covered')); miss=int(c.get('missed')); print(f'{cov/(cov+miss)*100:.2f}%')"
```

### 2.4 SBOM（CycloneDX）

CI 生成软件物料清单，作为 artifact 保留，便于漏洞排查和供应链审计：

| 位置 | 命令 | 产物 |
|---|---|---|
| `api` | `mvn -q org.cyclonedx:cyclonedx-maven-plugin:2.8.1:makeAggregateBom` | `api/target/bom.json` → `api-sbom` |
| `web` | `npx --yes @cyclonedx/cyclonedx-npm --output-file bom-web.json` | `web/bom-web.json` → `web-sbom` |
| `ibmiops-backend` | 同上（Maven） | `bff-sbom` |
| `ibmiops-frontend` | 同上（npm） | `frontend-sbom` |

- 后端 SBOM 在测试、依赖下载完成后运行；前端在 `npm ci` 之后运行。
- 不需要修改 `pom.xml` / `package.json`，插件用完整坐标调用。
- 下载 artifact 后可用 `jq` 或 CycloneDX 工具查看组件列表。

### 2.5 性能压测与慢查询

压测脚本在 `scripts/loadtest/`（k6），详细说明见 `scripts/loadtest/README.md`。

- `api-load.js`：`BASE_URL`（默认 `http://localhost:8080`）、`CLIENT_ID`、`CLIENT_SECRET`，`setup()` 先取 token；
- 分阶段 ramp-up（30s 升到 5 VU → 1m 升到 10 VU → 2m 保持 → 30s 降到 0）；
- 压测接口：`/api/v1/servers`、`/api/v1/servers/US400CND/orders?size=20`、可选的 `/api/v1/admin/audit?size=20`（需 `ADMIN_TOKEN`）；
- 阈值：`http_req_duration` p95 < 1000ms、`http_req_failed` rate < 5%，不达标时 k6 非 0 退出；
- 慢查询：调低 `app.query.slow-threshold-ms`（如 500）后重启，对照压测时间窗内的 warn 日志定位慢 SQL。

## 3. 发布（`.github/workflows/release.yml`）

触发：推送 `v*` tag（例如 `v0.2.0`）。

步骤：

1. checkout（`fetch-depth: 0`，需要完整历史）。
2. 生成 Release Notes：
   - 如果 `CHANGELOG.md` 有对应版本段落，取该段；
   - 否则用 `git log` 生成“自上一个 tag 以来”的提交列表。
3. `softprops/action-gh-release@v2` 创建 GitHub Release（含 `-` 的 tag 标记为 prerelease）。

发布示例：

```powershell
git tag v0.2.0
git push origin v0.2.0
```

## 4. 部署

- IBM i 上使用 `api/deploy/ibmi/` 的 `start.sh` / `stop.sh` / `upgrade.sh`，
  可选 Service Commander 托管。
- 目录：`/home/ibmiapi/{app,config,logs,run,upload}`；配置外部化到 `config/`。
- 脚本必须 LF 换行（`.gitattributes` 已配置 `*.sh text eol=lf`）。
- 详细步骤见 `docs/DEPLOYMENT.md` 第 3.9 节。

## 5. 备份与恢复

- `deploy/ibmi/backup-control.sh`：`SAVOBJ` 备份控制库 → IFS，保留最近 N 份（默认 7）。
- 建议用 `ADDJOBSCDE` 每天定时执行，并把 IFS 备份同步到离线介质。
- 恢复：`CPYFRMSTMF` 回 SAVF，再 `RSTOBJ` / `RSTLIB`；命令见 `deploy/ibmi/README.md`。

## 6. Storybook（`ibmi-ui`）

共享组件库在 `ibmi-ui` 里用 Storybook 做组件预览与文档。

- 技术栈：`storybook@11` + `@storybook/vue3-vite`（Vite 8，Node 24）。
- 配置：`.storybook/main.js` 匹配 `src/**/*.stories.js`，`viteFinal` 显式挂上 `@vitejs/plugin-vue`；
  `.storybook/preview.js` 注册 Element Plus、引入 `element-plus/dist/index.css`、配置最小 vue-i18n，
  并通过 `.storybook/preview.css` 提供最小 `--app-*` 变量。
- 已覆盖组件：`StatusTag`、`TimeText`、`AppPagination`（每个至少 2 个 story）。

```powershell
cd D:\AS400\ibmi-ui
npm run storybook        # 本地预览：http://localhost:6006
npm run build-storybook  # 静态构建：storybook-static/
```

产物：`storybook-static/`（已加入 `.gitignore`），可部署到任意静态托管。

## 7. Dependabot

三个仓库各自维护 `.github/dependabot.yml`：

| 仓库 | npm（前端） | maven（后端） |
|---|---|---|
| `ibmirestapi` | `/web` | `/api` |
| `ibmiops` | `/ibmiops-frontend` | `/ibmiops-backend` |
| `ibmiportal` | `/portal-frontend` | `/portal-backend` |

策略：

- npm / maven 每周检查；`minor` 与 `patch` 更新合并为一个分组 PR，`major` 单独提 PR；
- 每个生态最多 5 个 open PR（`open-pull-requests-limit`）；
- `github-actions` 每月检查，最多 3 个 open PR，同样按分组提交。

## 8. Lighthouse CI

Workflow：`.github/workflows/lighthouse.yml`。

- 触发：`push` / `pull_request` 到 `main`，以及手动 `workflow_dispatch`。
- 步骤：Node 22 → `web` 下 `npm ci` → `npm run build` →
  `treosh/lighthouse-ci-action@v12` 对 `web/dist` 起静态服务并运行 Lighthouse。
- 配置：仓库根 `lighthouserc.json`（desktop preset）。

| 断言 | 阈值 | 级别 |
|---|---|---|
| performance | ≥ 0.6 | warn |
| accessibility | ≥ 0.8 | warn |
| best-practices | ≥ 0.8 | warn |
| seo | - | off |

产物：`lighthouse-report` artifact（`lighthouse-report/` 下的 HTML/JSON 报告与 `.lighthouseci/` 原始结果），保留 14 天。
Lighthouse 步骤设置了 `continue-on-error: true`，只做提示，**不要**把它加进分支保护的必需检查。

## 9. 本机验证

不需要真的部署，可以在 Windows 上检查：

```powershell
# YAML 结构（有 Python 时）
python -c "import yaml,sys; [yaml.safe_load(open(f,encoding='utf-8')) for f in sys.argv[1:]]" `
  .github/workflows/ci.yml .github/workflows/release.yml .github/workflows/lighthouse.yml `
  .github/dependabot.yml

# JSON 结构
Get-Content lighthouserc.json -Raw | ConvertFrom-Json | Out-Null

# Storybook 静态构建（ibmi-ui）
cd D:\AS400\ibmi-ui; npm run build-storybook

# Shell 语法（有 Git Bash / WSL 时）
bash -n api/deploy/ibmi/start.sh

# k6 压测脚本语法（k6 运行时全局对象在 node 下不会被解析，仅检查语法）
node --check scripts/loadtest/api-load.js

# 换行检查：脚本中不应出现 CRLF（有输出即有 \r）
Select-String -Path api\deploy\ibmi\*.sh,deploy\ibmi\*.sh -Pattern "`r"
```

## 10. 监控与告警
API 暴露 `/actuator/prometheus`。告警资产在 `deploy/monitoring/`：

- `prometheus-alerts.yml`：可用性、5xx 错误率、认证失败、P95 延迟、连接池排队、JVM 堆。
- `alertmanager.example.yml`：webhook / 邮件接收示例。
- `README.md`：抓取配置、规则加载、指标来源与“没有 Prometheus 时的简化方案”。

本机验证：

```powershell
python -c "import yaml,sys; [yaml.safe_load(open(f,encoding='utf-8')) for f in sys.argv[1:]]" `
  deploy/monitoring/prometheus-alerts.yml deploy/monitoring/alertmanager.example.yml
```
