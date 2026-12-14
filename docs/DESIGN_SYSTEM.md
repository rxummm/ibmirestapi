# 设计系统约定

> 日期：2026-12-14
> 适用：`ibmirestapi/web`、`ibmiops/ibmiops-frontend`、`ibmiportal/portal-frontend`
> 依据：`UI_REVIEW.md`、`WEB_UI_REFERENCE.md`

## 1. Design tokens（写入各项目 `styles/theme.css` 的 `:root`）

```css
/* 字体 */
--app-font-xs: 12px;    /* 辅助、标签、表格次要信息 */
--app-font-sm: 13px;    /* 正文、表格、表单 */
--app-font-md: 14px;    /* 强调、按钮 */
--app-font-lg: 16px;    /* 区块标题 */
--app-font-xl: 20px;    /* 页面/品牌标题 */
--app-font-hero: 34px;  /* 仅登录页品牌标题 */

/* 图标 */
--app-icon-sm: 14px;
--app-icon-md: 16px;
--app-icon-lg: 20px;

/* 间距 */
--app-space-1: 4px;
--app-space-2: 8px;
--app-space-3: 12px;
--app-space-4: 16px;

/* 圆角 */
--app-radius-sm: 4px;
--app-radius-md: 6px;
--app-radius-lg: 10px;
--app-radius-pill: 999px;
```

阴影继续使用 `--app-shadow-sm/md`。

## 2. 使用规则

1. **禁止在 `.vue` 中写 `font-size: <数字>px`**：一律用 `var(--app-font-*)`。Element 内部覆盖除外。
2. **禁止硬编码颜色和阴影**：只用 `--app-*` 或 Element 语义变量（`--el-color-*`）。
3. 字号归并：9/11 → `xs`(12)；13 → `sm`；14/15 → `md`；16 → `lg`；19/24/26 → `xl`(20)；登录页品牌标题用 `hero`。
4. 间距只用 4/8/12/16；删除 `.mt1` 之类特例，保留刻度工具类。
5. 图标只用 14/16/20 三档。
6. 胶囊标签、圆点用 `--app-radius-pill`。

## 3. 组件约定

### 表格
- 全部开启 `border`（支持拖动列宽）。
- 金额等数值列右对齐并加 `font-variant-numeric: tabular-nums`。
- 操作列用 `el-button link`，普通 `primary`、危险 `danger`，间距 8px。
- 状态用 `el-tag` 语义类型，不在页面里散落颜色映射（逐步收敛到 `StatusTag`）。

### 表单
- 对话框内统一 `label-position="top"`。
- 行内查询栏控件宽度按内容：输入 180–200px，下拉 140–180px。
- 必填星号由 Element 默认即可；如隐藏，则在字段名后统一标记。

### 卡片与页面
- 页面统一 `el-card shadow="never"`，卡片内边距由 `--el-card-padding`（12px）控制。
- 页面容器 `.page-container` 内只放一个主卡片，避免卡片套卡片。

### 空态 / 错误 / 加载
- 空态：`el-empty :image-size="64"`。
- 错误：`el-alert type="error"` + 重试按钮。
- 首屏加载优先骨架屏，局部刷新用 `v-loading`。

### 焦点与可访问性
- 全局 `:focus-visible { outline: 2px solid var(--app-primary); outline-offset: 2px; }`。
- 图标按钮必须有 `aria-label`。

## 4. 布局与缓存

- 布局顺序：顶栏（48px）→ TagsView（32px）→ 主内容（8px padding）。
- TagsView 始终显示（即使只有一个标签）。
- 缓存：路由 `meta.cached=true` 的页面进入 `keep-alive :include="cachedViews"`，关闭标签即释放；刷新标签通过 `refreshKeys[path]` 自增重建。
- 非固定标签持久化到 localStorage（`<项目前缀>-visited-views`）。

## 5. 验收

- [ ] 三个项目 `npm run check`、`npm run build` 通过。
- [ ] `src/**/*.vue` 中无硬编码 `font-size: Npx`（Element 覆盖除外）、无 `rgba(`/十六进制颜色。
- [ ] 暗色模式逐页可读。
- [ ] 表格可拖动列宽、数值右对齐。
- [ ] TagsView 单个标签时隐藏，多标签可关闭/刷新/持久化。
