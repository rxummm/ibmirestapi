# 前端视觉一致性 Review

> 日期：2026-12-14
> 范围：`ibmirestapi/web`、`ibmiops/ibmiops-frontend`、`ibmiportal/portal-frontend`
> 视角：视觉统一 / 设计系统
> 状态：P0/P1/P2 已按 `DESIGN_SYSTEM.md` 落地（TagsView 单标签保持显示）

## 1. 结论

基础层已经统一：`--app-*` 主题变量、暗色模式、i18n、TagsView、表格边框、紧凑间距、同一套布局壳。

剩下的问题主要不是“某个页面丑”，而是**设计 token 不完整**，导致局部各写各的：

- 11 个不同的 `font-size` 值（9–26px 共 100 处声明）
- 2 处硬编码阴影
- 圆角 4 / 6 / 10 / 16 / 999 混用
- 间距工具类没有收敛到新加的 `--app-space-*`

## 2. 证据

```
distinct font-size values: 9, 11, 12, 13, 14, 15, 16, 19, 20, 24, 26
total font-size declarations: 100
hardcoded shadows: web/LoginView.vue, portal/LoginView.vue  (rgba(0,0,0,.12))
```

## 3. 发现与建议

### P0：直接影响一致性

1. **字体阶梯缺失**
   - 现状：9–26px 共 11 个值，9px 过小。
   - 建议定义并使用：
     ```
     --app-font-xs: 12px   辅助文字
     --app-font-sm: 13px   正文
     --app-font-md: 14px   强调
     --app-font-lg: 16px   区块标题
     --app-font-xl: 20px   品牌/页面标题
     --app-font-hero: 34px 仅登录页
     ```
     9px、11px、15px、19px、24px、26px 就近归并。
2. **硬编码阴影**
   - 登录卡片的 `0 18px 50px rgba(0,0,0,.12)` 改为 `var(--app-shadow-md)`。
   - 暗色模式下黑色阴影几乎不可见，应使用主题变量。
3. **圆角不统一**
   - 统一为 `--app-radius-sm 4` / `md 6` / `lg 10`，胶囊用 `999px`。
   - 登录卡片的 16px 改为 `var(--app-radius-lg)`。
4. **间距工具类未收敛**
   - `.mt1`、`.mb16` 与 `--app-space-1..4` 并存。
   - 建议只保留刻度类（如 `.mt-1/.mt-2/.mt-3/.mt-4`），删除特例值。

### P1：体验与复用

5. **图标尺寸无 token**：目前 12/14/16/18/20/26 混用，建议 `--app-icon-sm 14 / md 16 / lg 20`。
6. **表格数值列**：金额、ID 建议右对齐（或 ID 左对齐 + 金额右对齐），金额用 `font-variant-numeric: tabular-nums`。
7. **时间格式不统一**：有的用 `toLocaleString`，有的直接显示后端字符串。建议统一 `TimeText` 组件。
8. **状态标签映射重复**：每个页面各写一份 `statusType()`。建议 `StatusTag` + 字典。
9. **空态/加载/错误态重复**：各页手写 `el-empty` / `el-alert` / `v-loading`，尺寸和文案不一致。建议公共 `EmptyState`、`ErrorState`。
10. **表单 label 方式不一**：有的是 `label-position="top"`，有的是 `label-width="150px"`。建议按场景固定：对话框用 top，行内表单用固定宽度。
11. **卡片使用不一**：有的页面整页包 `el-card`，有的裸放；`shadow` 有 `never` 也有 `hover`。建议统一 `shadow="never"` + 统一内边距。
12. ~~TagsView 单个标签时仍占一行~~：已决定保持显示（单标签也显示），不做隐藏。
13. **焦点可见性**：只有部分按钮有 `:focus-visible`，建议全局加统一焦点环。

### P2：打磨

14. 首次加载用骨架屏替代整块 `v-loading`。
15. 小屏下表格横向滚动 / 操作列固定检查。
16. 语言切换按钮显示“目标语言”还是“当前语言”要统一（现在登录页与顶栏语义不一致）。
17. 登录页品牌信息（标志 + 标题 + 副标题）在卡片内只出现一次。
18. 暗色模式下逐页检查硬编码浅色背景。

## 4. 是否需要“学习设计 skill”

当前环境可用的 skill 只有 `opencode` 和 `report`，不是设计类，也不需要为这次 Review 加载。

视觉判断依据已经足够：
- 参考项目 `D:\vueprojects\iOpsDesk\web`（布局、主题、组件组织）
- Soybean Admin 的现代管理台风格
- 本项目已有的 `--app-*` token 体系与 `WEB_UI_REFERENCE.md`

如果你有公司的设计规范、Figma 稿或设计系统文件，发给我，我可以按它再校一遍。

## 5. 建议的下一步

1. 建 `tokens.css`（字体、图标、圆角、阴影、间距），替换特例值。
2. 抽三个基础组件：`StatusTag`、`TimeText`、`Empty/ErrorState`。
3. 清理硬编码阴影与过小字号（9px）。
4. 统一表单与卡片使用约定，写进 `WEB_UI_REFERENCE.md`。
