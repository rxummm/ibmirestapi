# 前端布局与样式参考（基于 iOpsDesk）

> 状态：P0 已实现（2026-12-14）
> 更新日期：2026-12-14
> 参考项目：`D:\vueprojects\iOpsDesk\web`
> 目标项目：`D:\AS400\ibmirestapi\web`（管理台）、`D:\AS400\ibmiops\ibmiops-frontend`（测试控制台）
> 要求：两个项目使用同一套 `--app-*` 变量、同名公共类、相同的 i18n 命名空间与门禁脚本。

## 1. 参考项目概况

- Vue 3.5 + Vite 5 + Element Plus 2.9 + Pinia + Vue Router 4 + vue-i18n 9 + axios
- `unplugin-auto-import` / `unplugin-vue-components` 按需引入 Element Plus
- 关键目录：

```
web/src/
├── layout/        # 布局壳：侧边栏、顶栏操作区
├── styles/        # theme.css / common.css / responsive.css
├── i18n/          # zh-CN.json / en-US.json / index.js
├── composables/   # useTheme、useTablePage、useColumnSettings...
├── components/    # DataTable、QueryBar、TagsView、RecursiveMenu...
├── constants/     # storageKeys、events、dict、errorCode
├── utils/         # storage、response
├── stores/        # menu、server、tags
├── router/
└── views/
scripts/
├── check-i18n.mjs # i18n key 门禁
└── check-routes.mjs
```

## 2. 布局结构（复刻目标）

参考项目的主布局：

```
el-container.app-layout (height: 100vh)
├── LayoutSidebar (el-aside, 220px / 折叠 64px)
│   ├── .brand（标题/图标，点击回首页）
│   └── el-scrollbar
│       └── el-menu.app-menu（collapse、unique-opened、default-active=route.path）
└── el-container.app-body
    ├── el-header.app-header（高度 50px）
    │   ├── 左：折叠按钮 + el-breadcrumb
    │   └── 右：LayoutHeaderActions
    ├── TagsView（多标签页，可选）
    └── el-main.app-main
        └── router-view + keep-alive（按 tagsStore 缓存）
```

### 顶栏操作区（LayoutHeaderActions）包含

| 功能 | 参考实现 | 本项目是否复刻 |
|---|---|---|
| 服务器下拉切换 | `el-select` + 切服务器需重新登录 | 改编：显示当前登录服务器（切换需重新登录） |
| 刷新当前页 | tagsStore.refreshView | P2（有 TagsView 后再做） |
| 主题色 | `useTheme` 5 种颜色 | ✅ P0 |
| 全屏 | Fullscreen API | ✅ P0（简单） |
| 明暗主题 | `html.dark` | ✅ P0 |
| 语言切换 | `setLocale` | ✅ P0 |
| 通知中心 | 需要后端通知 API | ❌ 不做（无此 API） |
| 用户菜单 | 个人资料 / 权限 / 退出 | 简化：用户名 + 退出登录 |
| 登录按钮 | 未登录时显示 | 不需要（管理台强制登录） |

### 响应式断点（responsive.css）

- `≥1920px`：表格/输入框放宽
- `≤1439px`：隐藏顶栏 server 文案、main padding 收窄
- `≤1200px`：侧边栏强制 64px、隐藏品牌文字
- `≤768px`：隐藏侧边栏、header 紧凑、dialog 95%、表单项间距缩小

## 3. 样式体系（复刻目标）

### 3.1 分层

```
styles.css
├── @import styles/theme.css      # CSS 变量 + Element Plus 映射
├── 全局 reset / body / .app-layout / .app-aside / .app-header / .app-main
└── main.js 另外引入
    ├── element-plus/dist/index.css
    ├── element-plus/theme-chalk/dark/css-vars.css
    ├── styles/common.css
    └── styles/responsive.css
```

### 3.2 theme.css：语义变量

- 统一使用 `--app-*` 变量，禁止在组件里写死颜色。
- Element Plus 主色由 `--rx-primary` 派生：
  ```css
  --el-color-primary: var(--rx-primary);
  --el-color-primary-light-3: color-mix(in srgb, var(--rx-primary) 70%, white);
  ```
- 明暗：`html.dark` 覆盖同一批变量。
- 主题色：`html[data-theme='green|purple|orange|cyan']` 只改 `--rx-primary`。
- 主要变量组：主色/语义色、背景与卡片、文字（text/regular/secondary/muted）、边框、侧边栏、hover、tag、尺寸（header 50px、sidebar 220/64px）、圆角、阴影、z-index。

### 3.3 common.css：公共类

- `.page-container` / `.page-container--fit`
- `.toolbar` / `.card-header` / `.header-actions`
- `.header-action-btn`（32×32 图标按钮）
- `.search-bar`（统一查询栏）
- `.table-wrapper`、`.stats-row`、`.stat-item`
- 工具类：`.flex-1`、`.count`、`.text-muted`、`.mt16`、`.mb16`

### 3.4 styles.css：布局骨架

`.app-layout`、`.app-aside`、`.brand`、`.menu-scroll`、`.app-menu`（含折叠态修正）、`.app-header`、`.app-main`、`.breadcrumb`、`.server-label`、表格主题变量、`.login-page` / `.login-card` / `.login-title`。

## 4. i18n 体系（复刻目标）

### 4.1 配置

```js
createI18n({
  legacy: false,
  globalInjection: true,
  locale: initialLocale(),       // 读 localStorage，默认 zh-CN
  fallbackLocale: 'zh-CN',
  messages: { 'zh-CN': zhCN, 'en-US': enUS },
})
```

- `setLocale(locale)`：更新 `i18n.global.locale.value`、写 localStorage、设置 `document.documentElement.lang`。
- Element Plus 语言通过 `App.vue` 的 `el-config-provider :locale` 切换。
- 语言包是 JSON，按命名空间组织。

### 4.2 本项目的命名空间约定

```
common     通用按钮、提示、状态
header     顶栏、主题、语言、全屏
menu       侧边栏菜单
login      登录页
server     服务器
admin      管理台通用
password   重置/修改密码
table      表格、分页、列设置
validation 表单校验
theme      主题色名称
```

### 4.3 门禁脚本

参考 `scripts/check-i18n.mjs`：
- 扫描 `src/**/*.{vue,js}` 中的静态 `t('key')` / `$t('key')`；
- 校验 key 在 zh-CN 与 en-US 中都存在，缺失则非 0 退出；
- 输出未被静态引用的 key（仅提示）。

本项目应复制并按 `src/i18n` 路径调整。

## 5. 其他可复用基础设施

| 模块 | 参考文件 | 说明 | 优先级 |
|---|---|---|---|
| 存储键登记 | `constants/storageKeys.js` | 所有 localStorage key 集中管理 | P0 |
| 安全存储 | `utils/storage.js` | 存储不可用时不抛异常 | P0 |
| 主题 | `composables/useTheme.js` | 明暗 + 5 主题色，模块加载即应用 | P0 |
| 响应式工具 | `composables/useTablePage.js` | 分页/筛选/URL 同步 | P1 |
| 列设置 | `composables/useColumnSettings.js` | 列显隐持久化 | P1 |
| 删除确认 | `composables/useConfirmDelete.js` | 统一确认框 | P1 |
| 数据表格壳 | `components/DataTable.vue` | 卡片头 + 列设置 + 工具栏 + 表格 + 分页 + 空状态 | P1 |
| 查询栏 | `components/QueryBar.vue` | 统一搜索区 | P1 |
| 分页 | `components/AppPagination.vue` | 统一分页 | P1 |
| 列设置 | `components/TableColumnSettings.vue` | 列显隐 | P1 |
| 状态标签 | `components/StatusTag.vue` | 状态色统一 | P1 |
| 时间显示 | `components/TimeText.vue` | 时间格式化 | P1 |
| 骨架屏 | `components/RxSkeleton.vue` | 首次加载 | P2 |
| 多标签页 | `components/TagsView.vue` + `stores/tags.js` | 页面缓存/刷新 | P2 |
| 递归菜单 | `components/RecursiveMenu.vue` | 动态菜单树 | P2 |
| 字典 | `constants/dict.js` + `useDict.js` | 枚举统一 | P2 |
| 事件常量 | `constants/events.js` | 如 server 切换事件 | P2 |

不适用（参考项目有、本项目没有对应后端能力）：

- 通知中心 / SSE 未读数
- 个人资料与权限申请弹窗
- 富文本编辑器、图表、导入导出
- 菜单权限驱动的动态路由（本项目是静态路由）

## 6. 当前项目现状

`ibmirestapi/web` 目前：

- 布局：`layouts/AdminLayout.vue`，固定 220px 侧边栏、顶栏显示管理员/服务器/token 倒计时，颜色写死。
- 样式：仅 `styles/index.css`（31 行，硬编码颜色）。
- 无 i18n、无主题切换、无暗色模式、无公共组件库、无 storage/composables。
- 页面：Login、Servers、PasswordReset、NotFound。

差距：

| 能力 | iOpsDesk | 当前 | 处理 |
|---|---|---|---|
| 主题变量 / 暗色 | ✅ | ❌ | P0 复刻 |
| 布局折叠 / 响应式 | ✅ | ❌ | P0 复刻 |
| i18n + 门禁 | ✅ | ❌ | P0 复刻 |
| 存储键 / 安全存储 | ✅ | ❌ | P0 复刻 |
| 公共组件（DataTable 等） | ✅ | ❌ | P1 复刻 |
| TagsView / keep-alive | ✅ | ❌ | P2 |
| 通知中心 / 图表 / 编辑器 | ✅ | ❌ | 不做 |

## 7. 复刻范围与优先级

### P0（本轮必须）

1. `styles/theme.css`、`styles/common.css`、`styles/responsive.css`、`styles.css`
2. `constants/storageKeys.js`、`utils/storage.js`
3. `composables/useTheme.js`
4. `i18n/index.js`、`i18n/zh-CN.json`、`i18n/en-US.json`
5. `App.vue` 使用 `el-config-provider`
6. `layouts/AdminLayout.vue` 重构：可折叠侧栏 + 顶栏（面包屑、主题色、暗色、语言、全屏、用户/退出）
7. 所有现有页面文案迁移到 i18n
8. `scripts/check-i18n.mjs` + `npm run check`

### P1（下一步）

- `DataTable`、`AppPagination`、`QueryBar`、`TableColumnSettings`、`StatusTag`、`TimeText`
- `useTablePage`、`useColumnSettings`、`useConfirmDelete`
- Servers / PasswordReset 页面接入 DataTable

### P2（按需）

- `TagsView` + `stores/tags.js` + keep-alive
- `RecursiveMenu`（如果菜单改为配置驱动）
- `RxSkeleton`、`DictSelect`、`useDict`
- Vite 按需引入 Element Plus（减小包体）

## 8. 实施任务清单

- [ ] 引入 `vue-i18n`
- [ ] 建立 `styles/` 四个文件并从 `main.js` 正确引入
- [ ] 建立 `i18n/` 语言包与 `setLocale/currentLocale`
- [ ] 建立 `storageKeys` 与 `storage` 工具
- [ ] 建立 `useTheme`
- [ ] `App.vue` 接入 `el-config-provider`（中文/英文 locale）
- [ ] 重构布局：侧栏折叠（持久化）、面包屑、顶栏操作区
- [ ] 登录页、服务器页、重置密码页文案迁移到 i18n
- [ ] 暗色模式与 5 种主题色可切换、刷新后保持
- [ ] 响应式断点验证（1440 / 1200 / 768）
- [ ] `check-i18n.mjs` 接入 `npm run check`
- [ ] `npm run build` 通过

## 9. 约定与验收

- 组件内**禁止硬编码颜色**，统一 `var(--app-*)`。
- 文案**禁止中文字面量**，统一 `t('...')`。
- localStorage key 只能来自 `storageKeys.js`。
- 新列表页优先使用 `DataTable`，不手写表格壳。
- 验收：`npm run check`（i18n）、`npm run build` 通过；明暗主题和语言切换刷新后保持。

## 10. 实现状态

- [x] P0 全部落地：`styles/`、`i18n/`、`storageKeys`、`storage`、`useTheme`、布局壳、现有页面文案迁移、`check-i18n` 门禁
- 验收结果：
  - `ibmirestapi/web`：74 个静态 i18n key，`npm run check` / `npm run build` 通过
  - `ibmiops/ibmiops-frontend`：209 个静态 i18n key，`npm run check` / `npm run build` 通过
  - 两个项目 `.vue` 组件中无硬编码十六进制颜色
- [x] P2 的 TagsView + keep-alive 已在三个前端实现（规范见 `TAGS_VIEW_SPEC.md`）
- 待办：P1（`DataTable`、`AppPagination`、`QueryBar`、列设置等公共组件）、Element Plus 按需引入
