# 前端 TypeScript 迁移与 OpenAPI 客户端生成方案

> 状态：规划稿（等当前 subagents 完成后开始实施）
> 日期：2026-12-14
> 范围：`ibmirestapi/web`（5174）、`ibmiportal/portal-frontend`（5175）。`ibmiops` 已下线，不迁移。

## 1. 目标

1. 前端逐步迁移到 TypeScript。
2. 根据后端 OpenAPI（`/v3/api-docs`）生成类型，减少字段漂移。
3. 每一步都可构建、可测试、可回滚，不做“大爆炸式”重写。

## 2. 原则

- **渐进**：`allowJs: true`，新代码用 TS，旧代码逐文件迁移。
- **一次一个项目**：先门户（5175），稳定后再管理台（5174）。
- **每步绿**：`lint + typecheck + test + i18n check + build` 必须通过。
- **不追求一开始就 strict**：先 `strict: false`，稳定后再收紧。
- **类型来自契约**：接口类型尽量来自 OpenAPI 生成文件，而不是手写重复。

## 3. 阶段计划

| 阶段 | 内容 | 每项目预计 |
|---|---|---|
| P0 | 工程配置：tsconfig、`vue-tsc`、`env.d.ts`、eslint TS 插件、`typecheck` 脚本 | 0.5–1 天 |
| P1 | API 层与 stores 类型化（使用 OpenAPI 生成的类型） | 1–2 天 |
| P1 进度 | ✅ portal 已完成（2026-12-15）：`src/api/*` 与 `src/stores/*` 已迁移为 TS，`typecheck / check / test / build / lint` 全绿 | — |
| P1 进度 | ✅ web 已完成（2026-12-15）：`src/api/*`、`src/stores/*` 迁移为 TS，接入 `@api-generated` 生成类型，`typecheck / check / test / build / lint` 全绿 | — |
| P2 | composables / utils / 公共组件泛型化，视图改 `<script setup lang="ts">` | 2–3 天 |
| P2 进度 | ✅ web 已完成（2026-12-15）：`composables/*`、`utils/*`、`constants/*`、`router`、`i18n` 迁移为 TS；`App.vue`、`layouts/*`、`components/**`、`views/**` 改为 `<script setup lang="ts">`（props/emits 泛型、表格插槽 row 出口收窄）。单元测试仍保留 `.spec.js`（P3 处理），`typecheck / check / test / build / lint` 全绿 | — |
| P3 | 收紧 `strict: true`、消除 `any`、旧 JS 文件清零 | 后续 |
| P3 进度 | ✅ portal 已完成（2026-12-15）：先开 `strictNullChecks + noImplicitAny` 修复 239 个错误，再直接开启 `strict: true` 并修完剩余 3 个（catch 变量 unknown 的错误状态码访问）。`typecheck / check / test / build / lint` 全绿。剩余 `any`：`api/http.ts` 的 axios 声明合并（`AxiosRequestConfig<D = any, P = any>`，必须与 axios 原声明一致）与 `components/RecordTable.vue` 的动态后端行 / 筛选条件（`Record<string, any>`，模板插槽需要）；其余动态数据已改为 `unknown` + 类型收窄或 `Record<string, unknown>`。 | — |
| P3 进度 | ✅ web 已完成（2026-12-15）：先开 `strictNullChecks + noImplicitAny` 修复 13 个错误（命令面板索引可选、tags store 的隐式 this/回调参数、wangEditor 缺少类型声明），再开启 `strict: true` 后直接 0 错误。`ApiRow` 由 `Record<string, any>` 收紧为 `Record<string, unknown>`，并据此修复 20 处视图访问；新增 `types/ui.ts`（表格列 / 状态标签类型）与 `utils/error.ts`（catch 变量 unknown 的收窄工具）。`src/**/__tests__/*.spec.js` 全部迁移为 `.spec.ts`，`src/` 下已无 `.js`。剩余 `any`：1 处，`api/http.ts` 的 axios 声明合并（`AxiosRequestConfig<D = any>`，必须与 axios 原声明保持一致）。`typecheck / check / test / build / lint` 全绿（75 个测试）。 | — |

## 4. 工程配置

### 4.1 依赖

```bash
npm i -D typescript vue-tsc @types/node
npm i -D @typescript-eslint/parser @typescript-eslint/eslint-plugin
```

### 4.2 `tsconfig.json`

```json
{
  "compilerOptions": {
    "target": "ES2022",
    "module": "ESNext",
    "moduleResolution": "Bundler",
    "lib": ["ES2022", "DOM", "DOM.Iterable"],
    "strict": false,
    "allowJs": true,
    "checkJs": false,
    "noEmit": true,
    "isolatedModules": true,
    "resolveJsonModule": true,
    "esModuleInterop": true,
    "skipLibCheck": true,
    "jsx": "preserve",
    "types": ["vite/client"],
    "baseUrl": ".",
    "paths": { "@/*": ["src/*"] }
  },
  "include": ["src/**/*.ts", "src/**/*.d.ts", "src/**/*.vue", "vite.config.ts"]
}
```

### 4.3 `src/env.d.ts`

```ts
/// <reference types="vite/client" />

declare module '*.vue' {
  import type { DefineComponent } from 'vue'
  const component: DefineComponent<Record<string, unknown>, Record<string, unknown>, unknown>
  export default component
}
```

### 4.4 脚本

```json
{
  "scripts": {
    "typecheck": "vue-tsc --noEmit",
    "gen:api": "openapi-typescript ../contracts/openapi.json -o src/types/api.d.ts"
  }
}
```

### 4.5 ESLint

在现有 flat config 中加入 `@typescript-eslint`，对 `*.ts` 与 `<script lang="ts">` 生效；Vue 规则保持不变。

## 5. OpenAPI 客户端生成

### 5.1 契约来源

```
ibmirestapi/api  ──/v3/api-docs──>  contracts/openapi.json  ──>  前端 src/types/api.d.ts
```

- API 启动后可导出：`curl http://localhost:8080/v3/api-docs -o contracts/openapi.json`（需要 token 时用管理员）。
- 前端仓库各自保存一份 `contracts/openapi.json` 快照（三个前端是独立仓库，不能相互引用）。
- `gen:api` 从该文件生成，不要求本地一定运行 API。

### 5.2 工具选择

| 用途 | 工具 | 说明 |
|---|---|---|
| 类型生成 | `openapi-typescript` | 输出 `.d.ts`，轻量，无运行时依赖 |
| 完整客户端（可选） | `openapi-fetch` | 基于生成的类型，类型安全的 fetch 封装 |
| 备选 | `openapi-generator`（typescript-axios） | 生成完整 axios 客户端，代码量大 |

推荐：**先只生成类型**，保留现有 `api/*.js` 封装，逐步加类型；以后需要再换 `openapi-fetch`。

### 5.3 通用类型约定

```ts
export interface ApiEnvelope<T> {
  code: string
  message: string
  data: T
  traceId?: string
}

export interface PageData<T> {
  content: T[]
  page: number
  size: number
  totalElements: number
}
```

后端已统一分页为 `{content,page,size,totalElements}`（订单、客户、审计、通知）。

### 5.4 字段命名

后端部分接口返回数据库大写列名（如 `ID`、`EVENT_TIME`）。约定：

- 在 `api/*` 层做归一化（大写 → camelCase）；
- 页面只使用归一化后的类型；
- 生成类型里保留原始字段名，归一化函数负责映射。

### 5.5 CI 校验

```bash
npm run gen:api
git diff --exit-code src/types/api.d.ts
```

API 契约变化后必须重新生成并提交，否则 CI 失败（防止字段漂移）。

## 6. 每个项目的迁移顺序

1. `main.js` → `main.ts`（Vite 原生支持）。
2. `router/index.ts`、`stores/*.ts`。
3. `api/*.ts`（引入生成类型与 `ApiEnvelope<T>` / `PageData<T>`）。
4. `utils/*.ts`、`composables/*.ts`。
5. `components/*.vue`：`<script setup lang="ts">`，`defineProps<Props>()`。
6. `views/*.vue`。
7. 最后把 `allowJs` 改 `false`、`strict` 改 `true`。

## 7. 类型模式与难点

### 7.1 通用表格组件（泛型）

```ts
interface Column<Row> {
  key: keyof Row & string
  label: string
  width?: number
  align?: 'left' | 'center' | 'right'
}

defineProps<{ rows: Row[]; columns: Column<Row>[] }>()
```

### 7.2 动态表数据

```ts
interface TablePayload {
  columns: string[]
  rows: unknown[][]
  page: number
  size: number
  totalElements: number
}
```

### 7.3 后端大写列名

```ts
interface AuditRow {
  ID: string
  EVENT_TIME: string
  CLIENT_ID: string | null
  STATUS: number | null
}
```

### 7.4 已知难点

| 难点 | 处理 |
|---|---|
| `el-table` 插槽的 `row` 是 `any` | 用 `#default="{ row }: { row: Order }"` 或包装组件 |
| i18n `t()` 返回 `string` | 统一走本地 `useI18n` 封装 |
| ECharts option 类型很宽 | 用 `EChartsOption`，避免逐项手写 |
| wangEditor 类型 | 官方类型可用，必要时局部 `any` + 注释 |
| 动态后端字段 | 边界处归一化，内部强类型 |
| Vue SFC 模板检查 | 必须用 `vue-tsc`，普通 `tsc` 不检查模板 |

## 8. 质量门禁

```json
{
  "scripts": {
    "verify": "npm run lint && npm run typecheck && npm test && npm run check && npm run build"
  }
}
```

CI 每个前端 job 增加 `npm run typecheck`（在 build 之前）。

## 9. 风险与缓解

| 风险 | 缓解 |
|---|---|
| 迁移期构建变红 | allowJs、逐文件迁移、每步提交 |
| 动态数据难以类型化 | 边界归一化 + 局部 `unknown` 收窄 |
| 与功能开发冲突 | 每个项目单独一轮，迁移期间冻结该项目的新功能 |
| OpenAPI 快照过期 | CI `gen:api` + diff 校验 |
| 时间成本 | 先 P0+P1，P2/P3 按收益推进 |

## 10. 工作量估算

| 项目 | P0 | P1 | P2 | P3 |
|---|---|---|---|---|
| portal | 0.5–1 天 | 1–2 天 | 2–3 天 | 后续 |
| web | 0.5–1 天 | 1–2 天 | 2–3 天 | 后续 |

## 11. 完成标准

- [ ] `vue-tsc --noEmit` 通过
- [ ] `openapi-typescript` 生成的文件已提交，CI diff 检查通过
- [ ] `npm run verify` 全绿
- [ ] `src/` 下不再有 `.js`（P3 完成时）
- [ ] `strict: true` 且无 `any` 逃逸（P3 完成时）

## 12. 回滚

- 每个阶段独立提交；
- 若某阶段失败，回退到上一个绿色提交；
- P0 不改变任何运行时行为，可随时撤销。
