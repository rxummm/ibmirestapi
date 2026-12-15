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
```

端到端 / 视觉快照测试使用 Playwright：

```bash
npx playwright install   # 首次运行前安装浏览器
npm run test:e2e         # 需要后端（http://localhost:8080）已启动
npx playwright test e2e/visual.spec.js --update-snapshots   # 更新视觉基线
```

开发端口为 **5174**（ibmiops 占用 5173），Vite 已配置代理：`/api` -> `http://localhost:8080`。

## 页面

| 路由 | 说明 |
| --- | --- |
| `/login` | 选择服务器 + 用户名/密码登录 |
| `/admin/servers` | 展示服务器（serverId、描述、capabilities、mock） |
| `/admin/password-reset` | 重置指定用户密码（服务器限定为 token 内可管理的服务器） |
| 其他 | `/`、`/admin` 重定向到 `/admin/servers`；未匹配路由显示 404 |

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
