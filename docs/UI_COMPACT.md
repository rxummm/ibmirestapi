# 前端紧凑化分析（不改代码）

> 日期：2026-12-14
> 范围：`ibmirestapi/web`、`ibmiops/ibmiops-frontend`、`ibmiportal/portal-frontend`
> 目标：更紧凑、减少无效留白，同时保持可读性和可点击性

## 1. 现状

| 项 | 当前值 | 位置 |
|---|---|---|
| 主内容 padding | 5px | `.app-main` |
| 查询栏 | gap 3px / padding 5px / margin-bottom 5px | `.search-bar` |
| 顶栏高度 | 50px | `--app-header-height` |
| 侧边栏 | 220px / 折叠 64px | `--app-sidebar-width` |
| 标签栏 | 36px | TagsView |
| 卡片内边距 | Element 默认 20px | `el-card` |
| 表格字号 | 14px（已统一） | 默认 |
| 表格单元格 | Element 默认 padding | 默认 |
| 表单项间距 | Element 默认 18px | 默认 |
| 对话框内边距 | Element 默认 20px | 默认 |
| 工具类 | `mt1=1px`、`mb16=16px`、`mt16` 已改名 | common.css |

主要浪费点：卡片 20px 内边距、表格行高、表单/对话框默认间距、工具类间距不统一（1px 和 16px 混用）。

## 2. 建议的间距刻度

先统一到 4px 刻度，再替换零散数值：

```
--app-space-1: 4px
--app-space-2: 8px
--app-space-3: 12px
--app-space-4: 16px
```

原则：页面内相邻元素只用这四档；删除 1px/5px/6px/10px 这类特例（除非是边框微调）。

## 3. 高价值、低风险（建议先做）

1. **Element Plus 变量统一**（一处生效，所有页面受益）：
   ```css
   :root {
     --el-font-size-base: 13px;      /* 正文，不低于 13px */
     --el-card-padding: 12px;
     --el-dialog-padding-primary: 16px;
     --el-form-item-margin-bottom: 12px;
   }
   ```
2. **表格紧凑**：
   ```css
   .el-table .cell { padding: 0 8px; line-height: 20px; }
   .el-table td.el-table__cell { padding: 5px 0; }
   .el-table th.el-table__cell { padding: 6px 0; }
   ```
   行高从默认约 40px 降到约 32px，一屏能多显示 2–3 行。
3. **卡片**：`el-card` 头/体 padding 12px，去掉卡片之间的重复 margin。
4. **标签栏**：36px → 32px，标签高度 26px → 22px。
5. **顶栏**：50px → 48px（图标按钮仍 28–32px）。
6. **工具类收敛**：`mb16` 改为 `mb12`（或统一 `mb2=8px`），删除 `mt1` 这种特例，间距只用刻度类。

## 4. 中价值

7. **对话框**：宽度按表单大小（480/640/720），表单 `label-width` 统一，底部按钮 8px 间距。
8. **筛选栏**：桌面端保持单行不换行，控件宽度按内容（输入 160–200px，下拉 140–160px）；小屏才换行。
9. **表格密度开关**：提供“默认/紧凑”切换并存 localStorage，照顾不同用户。
10. **分页**：上边距 12px → 8px，右对齐。
11. **标签页与面包屑**：两者都有导航信息，可考虑标签栏只在打开 ≥2 个标签时显示。
12. **面包屑**：字号 12px，图标 14px，段落间距 4px。

## 5. 低价值/可选

13. 侧边栏 220px → 200px（菜单项 padding 同步）。
14. 空状态图片 72px → 56px。
15. 卡片圆角 10px → 8px，阴影减淡。
16. 登录页表单间距（已较紧凑，可再减 4px）。

## 6. 不建议做

- 不要把正文缩到 12px 以下：表格和表单在 1080p 上会难读。
- 不要为了紧凑把可点击区域压到 28px 以下（尤其是触屏/鼠标精度差的场景）。
- 不要把所有 margin 设成 0：行与行之间需要 4–8px 区分。
- 不要逐页手改 padding：优先改共享变量和 `common.css`，否则以后又会不一致。

## 7. 建议的目标值

| 项 | 目标 |
|---|---|
| 主内容 padding | 8px（比 5px 稍松，避免贴边） |
| 查询栏 | gap 6px / padding 6px / margin-bottom 8px |
| 顶栏 | 48px |
| 标签栏 | 32px |
| 卡片内边距 | 12px |
| 表格行高 | ~32px |
| 表单行距 | 12px |
| 对话框内边距 | 16px |
| 正文字号 | 13px（最小 12px 仅用于辅助文字） |
