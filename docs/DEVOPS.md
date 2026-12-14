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
| `api` | JDK 11 → `mvn jacoco:prepare-agent test jacoco:report` | `api-surefire-reports`、`api-jacoco-report` |
| `mcp` | Node 22 → `npm ci` → `node --check` | - |
| `web` | Node 22 → `npm ci` → `npm audit --audit-level=high`（不阻断）→ `npm run build` | `web-npm-audit` |

### 2.2 ibmiops（`.github/workflows/ci.yml`）

触发：同上。

| Job | 步骤 | 产物 |
|---|---|---|
| `backend` | JDK 11 → `mvn jacoco:prepare-agent test jacoco:report` | `bff-surefire-reports`、`bff-jacoco-report` |
| `frontend` | Node 22 → `npm ci` → `npm audit --audit-level=high`（不阻断）→ `npm run build` | `frontend-npm-audit` |

说明：

- JaCoCo 用插件完整坐标执行，**不改 `pom.xml`**。
- `npm audit` 使用 `continue-on-error: true`，高危漏洞只告警；日志始终上传。
- surefire / 覆盖率报告用 `if: always()` 上传，测试失败时也能下载排查。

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

## 6. 本机验证

不需要真的部署，可以在 Windows 上检查：

```powershell
# YAML 结构（有 Python 时）
python -c "import yaml,sys; [yaml.safe_load(open(f,encoding='utf-8')) for f in sys.argv[1:]]" `
  .github/workflows/ci.yml .github/workflows/release.yml

# Shell 语法（有 Git Bash / WSL 时）
bash -n api/deploy/ibmi/start.sh

# 换行检查：脚本中不应出现 CRLF（有输出即有 \r）
Select-String -Path api\deploy\ibmi\*.sh,deploy\ibmi\*.sh -Pattern "`r"
```
