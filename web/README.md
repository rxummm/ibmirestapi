# IBM i REST API 管理控制台（web）

IBM i REST API（`ibmirestapi`，端口 8080）的管理员前端。管理员使用 IBM i（AS400）账号登录，登录后可查看服务器并重置其他用户的密码。

## 技术栈

- Vue 3 + Vite
- Element Plus（中文界面）
- Pinia（认证状态）
- Vue Router
- Axios

## 开发与构建

```bash
npm install
npm run dev     # http://localhost:5174
npm run build   # 产物输出到 dist/
npm run preview # 本地预览构建产物
npm run check   # 校验 i18n 中英文 key
npm run lint    # ESLint（flat config + eslint-plugin-vue）
npm run format  # Prettier 格式化
npm test        # Vitest 单元测试
npm run test:coverage # Vitest + v8 覆盖率（阈值见 vitest.config.js）
npm run analyze # 构建并生成包体分析 dist/stats.html
```

端到端 / 视觉快照测试使用 Playwright：

```bash
npx playwright install   # 首次运行前安装浏览器
npm run test:e2e         # 需要后端（http://localhost:8080）已启动
npx playwright test e2e/visual.spec.js --update-snapshots   # 更新视觉基线
```

开发端口为 **5174**（ibmiops 占用 5173），Vite 已配置代理：`/api` -> `http://localhost:8080`。

### 环境变量

可配置项见 [`.env.example`](.env.example)（会话续期 / 提醒阈值等）。需要自定义时复制为本地文件：

```bash
cp .env.example .env.local   # PowerShell: Copy-Item .env.example .env.local
```

`.env.local` 已被 `.gitignore`（`*.local`）忽略，不会提交到仓库。

### API 类型（生成文件）

`src/types/api.d.ts` 由 `npm run gen:api`（openapi-typescript，数据源 `contracts/openapi.json`）生成，
**不要手改**：需要调整时修改后端契约并重新生成。该文件已在 ESLint 与 Prettier 中忽略；
`npm run verify:api` 会重新生成并用 `git diff --exit-code` 检查是否漂移。

## 页面

| 路由                    | 说明                                                        |
| ----------------------- | ----------------------------------------------------------- |
| `/login`                | 选择服务器 + 用户名/密码登录                                |
| `/admin/servers`        | 展示服务器（serverId、描述、capabilities、mock）            |
| `/admin/password-reset` | 重置指定用户密码（服务器限定为 token 内可管理的服务器）     |
| 其他                    | `/`、`/admin` 重定向到 `/admin/servers`；未匹配路由显示 404 |

## 目录结构

```
web/
├─ index.html
├─ package.json
├─ vite.config.js
└─ src/
   ├─ main.js                  # 应用入口，注入 token / 401 处理
   ├─ App.vue
   ├─ api/
   │  ├─ http.js               # Axios 实例与拦截器
   │  ├─ auth.js               # 服务器列表、登录、/me
   │  ├─ servers.js            # 服务器列表、重置密码
   │  └─ unwrap.js             # 统一解包 { code, data } 信封
   ├─ components/
   │  ├─ PageHeader.vue
   │  ├─ ServerSelect.vue
   │  └─ TokenCountdown.vue    # 顶部令牌剩余时间
   ├─ layouts/
   │  └─ AdminLayout.vue      # 左侧菜单 + 顶部管理员信息
   ├─ router/
   │  └─ index.js
   ├─ stores/
   │  └─ auth.js              # token / 当前管理员（Pinia）
   ├─ styles/
   │  └─ index.css
   └─ views/
      ├─ LoginView.vue
      ├─ NotFoundView.vue
      └─ admin/
         ├─ ServersView.vue
         └─ PasswordResetView.vue
```

## 安全约定

- 浏览器不保存 IBM i 密码；登录拿到的 JWT 只保存在内存（Pinia）中，不写入 localStorage / sessionStorage，刷新页面后需重新登录。
- 界面不展示完整 JWT，只展示用户名、scope 与令牌剩余时间。
- Axios 请求拦截器自动附加 `Authorization: Bearer <token>`；响应 401 时清空认证状态并跳转 `/login`。

## 可访问性

- **自动化**：`npm test` 中的 `src/components/__tests__/a11y.spec.ts` 使用 axe-core 检查 `TimeText`、`StatusTag`、`DataTable`、`CommandPalette`。jsdom 没有真实布局与 canvas，无法计算颜色对比度，因此测试中关闭 `color-contrast` 规则，对比度改为人工检查。
- **语义与焦点**：主内容区是 `<main id="main-content" role="main">`，布局最前面提供 skip link；消息 / 通知容器带 `aria-live="polite"`。
- **键盘**：对话框内 Enter 提交表单、Esc 关闭；Ctrl+K / Cmd+K 打开命令面板。
- **动效**：`common.css` 中 `prefers-reduced-motion: reduce` 会把动画与过渡时长降到 0.01ms。

### 对比度人工检查清单（WCAG AA：正常文本 ≥ 4.5:1）

在浏览器中分别切换浅色 / 深色主题，用 DevTools 颜色选择器或 axe DevTools 扩展逐项确认：

- [ ] 正文与表格文本：`--app-text` / `--app-text-regular` on `--app-card-bg`
- [ ] 次要文本：`--app-text-muted` on `--app-card-bg`（浅色 `#6b6e76` ≈ 5.1:1，深色 `#8d9095` ≈ 5.2:1）
- [ ] 占位符文本：`--el-text-color-placeholder`（浅色 `#70747c` ≈ 4.7:1）
- [ ] 侧边栏菜单文本与选中项：`--app-sidebar-text` / `--app-text-on-primary` on `--app-primary`
- [ ] `StatusTag` 各种状态标签的文字
- [ ] 顶栏图标按钮、命令面板（Ctrl+K）的输入框与提示
- [ ] 网络离线 / 已恢复提示（`--app-warning` / `--app-success` 背景上的文字）
- [ ] 登录页表单标签、Caps Lock 提示与按钮
- [ ] 主要 / 次要 / 危险按钮的文字状态
