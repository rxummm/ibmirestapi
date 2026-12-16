# 前端壳层规范：页面头部、TagsView、标签缓存、标题同步

> 日期：2026-12-14
> 参考：`D:\vueprojects\iOpsDesk\web\src`（`layout/index.vue`、`components/TagsView.vue`、`stores/tags.js`、`router/index.js`）
> 适用：`ibmirestapi/web`、`ibmiops/ibmiops-frontend`、`ibmiportal/portal-frontend`

## 1. 页面头部

- 内容区顶部不再显示页面大标题（面包屑已经表达当前位置）。
- `PageHeader` 只保留操作按钮插槽；没有操作时整个头部不渲染。
- 删除不再使用的 `title` / `subtitle` / `description` / `eyebrow` props 与对应调用参数。
- i18n 里因此变成未引用的 key 可以清理（仅删除确认无其他引用的）。

## 2. TagsView（标签页）

放在顶栏下方、主内容上方，参考 `TagsView.vue`：

- 每个访问过的路由生成一个标签：图标（可选）+ 标题（`t(localeKey/titleKey)`）+ 关闭按钮。
- 固定标签（affix，通常是首页/默认页）不可关闭。
- 点击当前标签：刷新当前视图（闪烁反馈）。
- 点击其他标签：跳转。
- 鼠标中键关闭标签。
- 右键菜单：刷新、关闭当前、关闭其他、关闭全部。
- 标签栏横向滚动（滚轮），并自动滚动到当前标签。
- 标签持久化到 localStorage（固定标签除外），刷新浏览器后恢复。

## 3. tags store

参考 `stores/tags.js`：

```
state:   visitedViews[], cachedViews[], refreshKeys{}
actions: init(resolveMeta), addView(view), closeView(view), closeOthers(view),
         closeAll(), refreshView(view), clear(), isAffix(view), syncCache()
```

- `view = { path, titleKey, icon?, affix?, cacheName? }`
- `cachedViews` = 有 `cacheName` 的已访问路由。
- `refreshKeys[path]` 自增，用于强制重建组件。

## 4. keep-alive

- 布局里：
  ```vue
  <router-view v-slot="{ Component, route }">
    <keep-alive :include="tagsStore.cachedViews" :max="20">
      <component :is="Component" :key="route.path + '-' + (tagsStore.refreshKeys[route.path] || 0)" />
    </keep-alive>
  </router-view>
  ```
- 需要在路由 `meta` 上声明 `cached: true` 的页面才进缓存（通常是列表/查询页）。
- 关闭标签后对应缓存自动移除。

## 5. 浏览器标题跟随语言

现有问题：`document.title` 只在路由跳转时计算一次，切换语言后仍是旧语言。

要求：

```js
function updateTitle(route) {
  const appName = i18n.global.t('common.appName')
  const page = route.meta?.titleKey ? i18n.global.t(route.meta.titleKey) : ''
  document.title = page ? `${page} - ${appName}` : appName
}

router.afterEach((to) => updateTitle(to))
watch(i18n.global.locale, () => updateTitle(router.currentRoute.value))
```

（各项目按自己的 i18n 实例字段名调整，如 `localeKey`。）

## 6. i18n 新增键

```
tags:
  refresh        刷新
  closeCurrent   关闭当前
  closeOthers    关闭其他
  closeAll       关闭全部
  refreshDone    已刷新
  affixWarning   固定标签不可关闭
```

中英文都要补齐。

## 7. 各项目路由与固定标签

| 项目 | 固定标签 | 可缓存页面（建议） |
|---|---|---|
| web | `/admin/dashboard` | dashboard、servers、clients、token-tool、system、audit、access |
| ibmiops（已下线） | `/servers` | metadata、query、modules/*、logs、password |
| portal | `/`（首页） | data、query、orders、customers、password |

登录页、403、404 不生成标签。

## 8. 默认页与固定标签的修改位置（web）

| 目的 | 文件 |
|---|---|
| 固定标签（不可关闭） | `web/src/stores/tags.ts` 的 `AFFIX_VIEWS` |
| 默认路由 / `meta.affix` | `web/src/router/index.ts`（`/admin` 的 redirect、dashboard 的 meta、守卫里的默认跳转） |
| 点击首页/品牌按钮的去向 | `web/src/layouts/AdminLayout.vue` 的 `goHome()` |
| 登录后的默认页 | `web/src/views/LoginView.vue` 的 `redirectTarget()` |

修改时四处要一起改，否则会出现“默认页与固定标签不一致”或“登录后跳到别的页面”。

## 9. 验收

- [ ] 内容区标题块消失，操作按钮仍可用。
- [ ] 访问页面生成标签，关闭/关闭其他/关闭全部/刷新可用。
- [ ] 刷新浏览器后非固定标签恢复。
- [ ] 缓存的页面切换回来保留状态；刷新标签后状态重置。
- [ ] 切换中英文后，页面文案、菜单、**浏览器标签标题**同时更新。
- [ ] `npm run check` 与 `npm run build` 通过。
