# i18n 配置指南

> 日期：2026-12-16
> 适用：`ibmirestapi/web`（5174）、`ibmiportal/portal-frontend`（5175）
> 技术：vue-i18n 9（`legacy: false`）

## 1. 文件位置

| 项目 | 语言包 | 实例配置 |
|---|---|---|
| web | `src/i18n/zh-CN.json`、`src/i18n/en-US.json` | `src/i18n/index.ts` |
| portal | `src/i18n/zh-CN.json`、`src/i18n/en-US.json` | `src/i18n/index.ts` |

- 默认语言 `zh-CN`，回退语言也是 `zh-CN`。
- 当前语言保存在 localStorage（`<项目前缀>-locale`）。
- `setLocale(locale)` 会同时更新语言包实例和 `document.documentElement.lang`。

## 2. 语言包结构

嵌套 JSON，点号路径对应嵌套层级：

```json
{
  "menu": { "inventory": "库存查询" },
  "inventory": {
    "title": "库存查询",
    "total": "共 {total} 条",
    "empty": "没有符合条件的记录"
  }
}
```

约定命名空间：

```
common     通用按钮、提示
header     顶栏、主题、语言
menu       菜单标题（与后端 MENU.TITLE_KEY 对应）
theme      主题色名称
validation 表单校验
<feature>  页面/功能专用（如 inventory、orders、ops）
```

## 3. 在代码中使用

组件内：

```vue
<script setup lang="ts">
import { useI18n } from 'vue-i18n'
const { t, te } = useI18n()
</script>

<template>
  <h2>{{ t('inventory.title') }}</h2>
  <span>{{ t('inventory.total', { total: rows.length }) }}</span>
</template>
```

组件外（router、store、axios 拦截器）：

```ts
import { i18n } from '@/i18n'
i18n.global.t('common.networkError')
```

动态 key 先用 `te()` 判断，避免直接显示原始 key：

```ts
const label = te(`status.${code}`) ? t(`status.${code}`) : code
```

## 4. 新增页面 / 内容的步骤

1. 两个语言包同时添加 key（菜单标题 + 页面文案）。
2. 菜单标题：
   - 门户：后端 `MENU.TITLE_KEY`（如 `menu.inventory`），语言包里必须有同名 key；
   - 管理台：路由 `meta.titleKey`（如 `menu.inventory`）。
3. 路由 `meta.titleKey` 用于面包屑、标签页和浏览器标题。
4. Element Plus 内置文案由 `App.vue` 的 `el-config-provider` 自动切换，无需处理。
5. 运行校验：

```powershell
cd D:\AS400\ibmirestapi\web;            npm run check
cd D:\AS400\ibmiportal\portal-frontend; npm run check
```

## 5. 校验脚本

`scripts/check-i18n.mjs`：

- 扫描 `src/**/*.{vue,js,ts}` 里的静态 `t('...')` / `$t('...')` 调用；
- 校验每个 key 在 `zh-CN` 与 `en-US` 中都存在，缺失则非 0 退出；
- 同时校验后端会下发的菜单 key（`src/constants/backendMenuKeys.ts`，与 API 的 `MENU.TITLE_KEY` 保持一致）；
- 输出“未被静态引用”的 key 作为提示（不阻断）。

**不会被检查的情况**：动态拼接的 key（`t('status.' + code)`）。建议改成映射表，或确保每个可能值都存在于语言包。

## 6. 常见问题

| 现象 | 原因 | 处理 |
|---|---|---|
| 页面显示 `menu.xxx` 原文 | 语言包缺少该 key | 补两个语言包后重跑 `npm run check` |
| `npm run check` 失败 | 只加了一种语言，或 t() 拼写错误 | 按报错补 key |
| 切换语言后标题不变 | 浏览器标题需要监听 locale 重算 | 已实现（`updateTitle` + `watch(locale)`） |
| Element 组件文案仍是英文/中文 | `el-config-provider` 的 locale 未跟随 | 检查 `App.vue` |

## 7. 约定

- 组件里禁止中文字面量，统一 `t()`。
- 参数用 `{name}` 占位。
- 日期/金额/数字用 `Intl`（`utils/format.ts`、`utils/intl.ts`），不要手工拼接。
- 新增 key 时同一次改动里补齐中英文。
