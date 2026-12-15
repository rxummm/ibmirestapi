# 前端 Code Review（web + portal）

> 日期：2026-12-15
> 范围：`ibmirestapi/web`（5174）、`ibmiportal/portal-frontend`（5175）
> 方式：静态扫描（模式匹配 + 逐项人工确认）+ typecheck / i18n / 测试 / 构建结果
> 结论：没有发现高危问题；主要是可维护性和一致性方面的中低风险项。

## 1. 已确认良好的部分

| 检查 | web | portal |
|---|---|---|
| `console.log` / `debugger` | 0 | 0 |
| `@ts-ignore` / `@ts-expect-error` | 0 | 0 |
| `v-html`（XSS 风险点） | 0 | 0 |
| 空 `catch {}` | 0 | 0 |
| `TODO` / `FIXME` | 0 | 0 |
| 硬编码 `http://` | 0 | 0 |
| `window.open` 未加 `noopener` | — | 0（已加） |
| localStorage 直连 | 仅 `utils/storage.ts` 与测试 | 仅 `utils/storage.ts` |
| TypeScript | `strict: true`，`allowJs: false` | `strict: true` |
| Lint / 测试 / 构建 | 通过 | 通过 |

## 2. 发现的问题

| ID | 级别 | 问题 | 证据 | 建议 |
|---|---|---|---|---|
| R-01 | 中 | **OpenAPI 生成类型没有 CI 漂移检查** | 两个项目都有 `contracts/openapi.json` 和 `gen:api`，但 CI 没有执行“重新生成 + git diff” | 在 CI 加 `npm run gen:api && git diff --exit-code src/types/api.d.ts`，API 契约变化时强制更新 |
| R-02 | 中 | **超大单文件组件** | portal `OrdersView.vue` 53 KB、`CalendarView.vue` 50 KB；web `AdminLayout.vue` 33 KB、`AccessView.vue` 35 KB | 把筛选/分页/导出、日历视图切换等逻辑抽成 composable，表格/对话框拆子组件 |
| R-03 | 中 | **定时器缺少统一管理** | `setInterval`：web 2 处、portal 6 处；`setTimeout`：web 13、portal 12 | 抽 `useInterval` / `useTimeout` composable，在 `onUnmounted` 自动清理，避免 keep-alive 场景泄漏 |
| R-04 | 低 | **未使用的组件（死代码）** | web：`PageHeader.vue`、`DictSelect.vue`、`TableActions.vue`；portal：`PageHeader.vue` 均无任何 import | 要么在页面采用，要么删除 |
| R-05 | 低 | **两个前端重复实现同一批组件** | DataTable、StatusTag、TimeText、AppPagination、QueryBar、RxSkeleton、TagsView、CommandPalette、ServerSelect、IconPicker、DictSelect、TableActions、ErrorBoundary | 已决定不接入 `@ibmi/ui`；建议至少保留一份“行为对照测试”，改动时两边同步 |
| R-06 | 低 | **`any` 残留** | web 3 个 token、portal 9 个（含 axios 声明合并、动态表格行） | 动态表格行可用泛型 `Row extends Record<string, unknown>` 进一步收窄；axios 合并保留 |
| R-07 | 低 | **i18n 动态 key 无法静态校验** | 后端 `MENU.TITLE_KEY`（如 `orders.action.edit`）由数据提供，`check-i18n` 只检查源码里的静态 `t()` | 维护一份“后端会下发的 titleKey 清单”并在检查脚本里校验，或由 API 提供 `/meta/i18n-keys` |
| R-08 | 低 | **没有页面级自动化测试** | 单元测试覆盖组件/store，但 Playwright E2E 已移除 | 如需要，可用 Vitest + @vue/test-utils 对关键 view 做挂载测试 |
| R-09 | 低 | **可访问性只做了手工补充** | 已补 aria-label、focus-visible、键盘操作，但没有自动化检查 | 引入 `vitest-axe` 或在 CI 跑 axe-core 扫描 |
| R-10 | 低 | **构建产物偏大** | Element Plus / ECharts / wangEditor chunk 均 >500 kB（已按需引入并分包） | 后续可按页面懒加载 ECharts/编辑器 |
| R-11 | 信息 | **生成文件已提交** | `src/types/api.d.ts`（约 79 KB） | 保留提交（便于离线 typecheck），但应禁止手改并在 lint/prettier 中忽略 |

## 3. 每个项目的构建/质量门禁

| 命令 | web | portal |
|---|---|---|
| `npm run typecheck` | ✅ | ✅ |
| `npm run check`（i18n） | ✅ 513 key | ✅ 393 key |
| `npm test` | ✅ 75 | ✅ 48 |
| `npm run build` | ✅ | ✅ |
| `npm run lint` | ✅ | ✅ |

## 4. 建议的修复顺序

1. **R-01** 契约漂移检查（CI，收益最高、成本最低）
2. **R-03** 定时器统一清理
3. **R-02** 拆分最大的 2–3 个组件
4. **R-04** 删除或采用未使用组件
5. 其余按需（R-05 ~ R-11）

## 5. 说明

- 本次 review 是对两个前端源码的静态审查 + 门禁结果，没有进行浏览器逐页点击。
- 后端（`ibmirestapi/api`、`portal-backend`）不在本次范围内，其审查见 `ANALYSIS_REPORT_20261214.md` 和 `CODE_REVIEW_202612141231.md`。

## 6. 后续处理状态

| ID | 状态 | 处理 |
|---|---|---|
| R-01 | ✅ 已处理 | `verify:api` 脚本；web CI 已接入，`ibmiportal` 新建了 CI workflow |
| R-02 | ✅ 已处理 | 拆分 OrdersView、CalendarView、AdminLayout、AccessView 为子组件 + composables |
| R-03 | ✅ 已处理 | `useInterval` / `useTimeout`，随卸载与 keep-alive 自动清理 |
| R-04 | ✅ 已处理 | web 采用 `DictSelect` 与 `TableActions`；`PageHeader` 在两个项目均删除 |
| R-05 | ✅ 已记录约定 | 不共享 `@ibmi/ui`；公共组件改动必须同轮同步另一项目 |
| R-06 | ✅ 已处理 | any 仅剩 axios 声明合并（web 1、portal 2） |
| R-07 | ✅ 已处理 | 后端下发的 12 个 `MENU.TITLE_KEY` 纳入 i18n 校验 |
| R-08 | ✅ 已处理 | 页面级测试：web `ClientsView`、portal `CustomersView` |
| R-09 | ✅ 已处理 | 接入 `vitest-axe` 组件扫描 |
| R-10 | ⚠️ 部分 | ECharts / wangEditor 改为动态加载（vendor 体积不变，加载时机改善） |
| R-11 | ✅ 已处理 | `api.d.ts` 加入 Prettier/ESLint 忽略并文档化 |

另外还完成了 12 项体验优化：多标签页会话同步、离线提示、首屏骨架屏、表格固定表头/复制/行双击/回到顶部、登录聚焦与 Caps Lock、桌面通知、键盘提交、`prefers-reduced-motion`、AA 对比度、`role="main"`/skip link/`aria-live`、`EmptyState`/`ErrorState`、动画时长 token。

同时补充了会话体验：到期前 2 分钟提醒（可续期或退出）、到期提示框，以及管理台 `POST /api/v1/admin/auth/refresh`。

### R-05 跨项目重复组件的约定

已决定不接入 `@ibmi/ui`。为避免两个前端漂移：

- 公共组件清单：`DataTable`、`StatusTag`、`TimeText`、`AppPagination`、`QueryBar`、`RxSkeleton`、`TagsView`、`CommandPalette`、`ServerSelect`、`IconPicker`、`DictSelect`、`TableActions`、`ErrorBoundary`。
- 修改其中任何一个时，必须在同一轮同步另一个项目，并在提交说明中写明“同步 web/portal”。
- `@ibmi/ui`（`D:\AS400\ibmi-ui`）保留为参考实现，不接入、不发布。
