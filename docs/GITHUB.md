# 放到 GitHub：建仓库与首次推送

## 1. 仓库划分

推荐两个独立仓库（互不影响，各自 CI）：

| 仓库 | 目录 | 内容 |
|---|---|---|
| `ibmirestapi` | `D:\AS400\ibmirestapi` | api、mcp、docs |
| `ibmiops` | `D:\AS400\ibmiops` | ibmiops-backend、ibmiops-frontend |

`ibmirestapi-web`（管理控制台）以后有需要再单独建。

> 注意：两个目录目前都还不是 git 仓库（`git status` 会报错），需要先在各自目录初始化。

## 2. 推送前检查

根目录已有 `.gitignore` / `.gitattributes`（`target/`、`node_modules/`、`dist/`、日志会被忽略）。

```powershell
cd D:\AS400\ibmirestapi
git init
git branch -M main
git add .
git status          # 确认 target/、node_modules/ 没有被加入
git commit -m "Initial commit: IBM i REST API, MCP adapter and docs"
```

`ibmiops` 同理：

```powershell
cd D:\AS400\ibmiops
git init
git branch -M main
git add .
git commit -m "Initial commit: ibmiops BFF and Vue console"
```

## 3. 在 GitHub 创建仓库

### 方式 A：网页

1. 打开 https://github.com/new
2. Repository name：`ibmirestapi`
3. 选 Private（内部项目）
4. **不要**勾选 Add README / .gitignore / license（本地已有内容）
5. Create repository

然后：

```powershell
cd D:\AS400\ibmirestapi
git remote add origin https://github.com/<你的账号>/ibmirestapi.git
git push -u origin main
```

### 方式 B：GitHub CLI

```powershell
gh auth login
cd D:\AS400\ibmirestapi
gh repo create ibmirestapi --private --source . --remote origin --push
```

`ibmiops` 重复一次即可。

## 4. 认证方式

- HTTPS：需要 Personal Access Token 作为密码（推荐 `gh auth` 或凭据管理器）。
- SSH：
  ```powershell
  git remote set-url origin git@github.com:<你的账号>/ibmirestapi.git
  ```

## 5. 分支保护与 CI

推上去后：

1. GitHub → Settings → Branches → Add rule，保护 `main`：
   - Require a pull request before merging
   - Require status checks（选 CI）
   - 禁止 force push
2. Actions 会自动识别 `.github/workflows/ci.yml`，每次 push / PR 运行：
   - `ibmirestapi`：JDK 11 + `mvn test`（api）
   - `ibmiops`：JDK 11 + `mvn test`（backend），Node 22 + `npm ci && npm run build`（frontend）

本地等价检查（不依赖 GitHub）：

```powershell
powershell -ExecutionPolicy Bypass -File D:\AS400\ci.ps1
```

它会依次运行：API 测试、BFF 测试、前端 `npm ci` + 构建、MCP 语法检查。

## 6. 凭据与 Secrets

- **不要**把 IBM i 账号、client secret、JWT 私钥提交进仓库。
- 当前 CI 不需要 IBM i 凭据（测试用 H2 mock）。
- 以后若要自动部署，在 Settings → Secrets and variables → Actions 添加：
  `IBMI_HOST`、`IBMI_DB_USER`、`IBMI_DB_PASS`、`IBMI_CLIENT_IOPS_SECRET` 等。

## 7. 发布与版本

- 代码合并后用 tag 标记：
  ```powershell
  git tag -a v0.1.0 -m "First working skeleton"
  git push origin v0.1.0
  ```
- GitHub → Releases 里写变更说明。
- API 的版本号在 `api/pom.xml`，MCP 在 `mcp/package.json`，BFF 在 `ibmiops-backend/pom.xml`，前端在 `ibmiops-frontend/package.json`。

## 8. 常见问题

| 问题 | 处理 |
|---|---|
| 推送被拒（non-fast-forward） | 先 `git pull --rebase origin main` |
| 大文件超过 100MB | 不要提交 jar / node_modules，检查 `.gitignore` |
| 换行变成 CRLF | `.gitattributes` 已配置 `*.sh eol=lf` |
| 提交了 secret | 立刻在 API 端轮换，并从历史中移除（`git filter-repo`） |
| 中文文件名/内容乱码 | 确保文件为 UTF-8，`git config core.quotepath false` |
