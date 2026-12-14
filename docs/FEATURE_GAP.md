# 功能差距：iOpsDesk 参考项目 vs 5175 用户门户

> 日期：2026-12-14
> 参考：`D:\vueprojects\iOpsDesk\web`（Vue 3 管理 Demo）
> 目标：`D:\AS400\ibmiportal\portal-frontend`（用户门户）

## 1. 已具备

| 功能 | 说明 |
|---|---|
| 布局壳（折叠侧栏、顶栏、面包屑） | 已复刻 |
| 主题色 / 暗色 / 响应式 | 已复刻 |
| i18n（中英文）+ 门禁脚本 | 已复刻 |
| TagsView + keep-alive 标签缓存 | 已复刻 |
| 浏览器标题跟随语言 | 已实现 |
| 登录 + 服务器选择 | 门户自有 |
| 菜单权限等级（USE/VIEW/NONE） | 已实现 |
| 请求日志（ibmiops） | 参考项目没有 |

## 2. 参考项目有、门户还没有

| 功能 | 参考实现 | 缺什么 | 优先级 |
|---|---|---|---|
| Excel / PDF 导出 | `Orders.vue` + 后端导出接口 | API 导出端点 + 前端按钮 | 高 |
| Excel 导入 | `Orders.vue` 上传 | API 导入端点 + 错误行提示 | 高 |
| 统计条（按状态聚合金额/数量） | `GET /orders/stats` + `stats-row` | API 聚合接口 | 中 |
| 列设置 / 列显隐持久化 | `TableColumnSettings` + `useColumnSettings` | 公共组件 | 中 |
| 统一表格壳 / 查询栏 / 分页组件 | `DataTable`、`QueryBar`、`AppPagination` | P1 公共组件 | 中 |
| 表格状态同步到 URL | `useTablePage` | composable | 低 |
| 字典选择 `DictSelect` | 有 | 字典常量 + 组件 | 中 |
| 骨架屏 | `RxSkeleton` | 组件 | 低 |
| 通知中心 + SSE 未读数 | `LayoutHeaderActions` + 通知后端 | 通知 API/表 | 中 |
| 用户资料弹窗 | `UserProfileDialog` | profile API | 低 |
| 权限申请与审批闭环 | `ACCESS_REQUEST` + 审批页 | 申请/审批 API 与页面 | 中（C 方案后续） |
| 菜单权限申请目录 | `/access/catalog` | 目录接口 | 中 |
| 图表（ECharts） | 监控页 | 监控 API | 低 |
| 富文本编辑器（备注） | wangEditor | 订单备注字段 | 低 |
| 审计日志页面 | `AuditLog.vue` | 管理台已有，门户不需要 | - |
| 菜单/路由/权限管理页面 | 管理端页面 | 属于管理台（5174） | - |
| 顶部服务器切换 | 顶栏下拉 + 重新登录 | 门户目前是登录时选择 | 设计不同，暂不改 |

## 3. 建议顺序

1. 订单页复杂筛选（本轮进行中）
2. 导出 / 导入（Excel）
3. 统计条
4. 列设置与统一表格组件
5. 权限申请/审批（C 方案第二阶段）
6. 通知中心
7. 其余（字典、骨架屏、图表、富文本）

## 4. 本轮进展（2026-12-14）

| 项 | 状态 |
|---|---|
| 复杂筛选、服务端分页、统计 | ✅ 门户订单页 |
| 订单详情 / 编辑 / 删除 / 批量删除 | ✅ 后端接口 + 前端（进行中） |
| 列设置 | ✅ 门户订单页（进行中） |
| 登录欢迎提示 | ✅ 门户（进行中） |
| 删除权限收紧 | ✅ `orders.write` 只授予 `write-groups` 组（默认 GRPADMIN），不再人人可写 |
| 批量授权（管理台） | ✅ 批量接口 + 管理台“批量授权”对话框 |
| 大表格性能 | ✅ keyset 游标接口 + 门户“加载更多”；单页上限 100，暂不需要虚拟滚动 |
| Excel 导出/导入 | ✅ API + BFF + 门户订单页导出/导入按钮 |
