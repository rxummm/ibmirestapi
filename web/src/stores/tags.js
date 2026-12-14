import { defineStore } from 'pinia'
import { STORAGE_KEYS } from '../constants/storageKeys'
import { readJson, removeKey, writeJson } from '../utils/storage'

/**
 * 固定标签：通常是控制台的默认首页，任何情况下都不可关闭。
 * titleKey 指向 i18n 文案，切换语言时标签标题会跟着重新渲染。
 */
const AFFIX_VIEWS = [
  { path: '/admin/servers', titleKey: 'menu.servers', icon: 'Monitor', affix: true },
]

function loadVisited() {
  const saved = readJson(STORAGE_KEYS.visitedViews, [])
  if (!Array.isArray(saved)) return []

  const seen = new Set()
  return saved.filter((view) => {
    if (!view || !view.path || view.affix) return false
    if (seen.has(view.path)) return false
    seen.add(view.path)
    return true
  })
}

function persist(views) {
  writeJson(
    STORAGE_KEYS.visitedViews,
    views.filter((view) => !view.affix),
  )
}

function freshAffixViews() {
  return AFFIX_VIEWS.map((view) => ({ ...view }))
}

export const useTagsStore = defineStore('tags', {
  state: () => ({
    visitedViews: [...freshAffixViews(), ...loadVisited()],
    cachedViews: [],
    refreshKeys: {},
  }),

  actions: {
    /**
     * 用当前路由表对账持久化标签：丢弃已不存在的路由，
     * 并按 meta.cached 重新计算 keep-alive 的组件名。
     */
    init(resolveMeta) {
      const saved = this.visitedViews
        .filter((view) => !view.affix)
        .flatMap((view) => {
          const meta = resolveMeta ? resolveMeta(view.path) : {}
          if (meta === null) return []
          return [
            {
              ...view,
              titleKey: view.titleKey || meta.titleKey,
              cacheName: meta.cacheName || undefined,
            },
          ]
        })
      this.visitedViews = [...freshAffixViews(), ...saved]
      persist(this.visitedViews)
      this.syncCache()
    },

    addView(view) {
      const existing = this.visitedViews.find((item) => item.path === view.path)
      if (existing) {
        let changed = false
        if (view.icon && !existing.icon) {
          existing.icon = view.icon
          changed = true
        }
        if (view.cacheName && !existing.cacheName) {
          existing.cacheName = view.cacheName
          changed = true
        }
        if (changed) this.syncCache()
        return
      }

      const next = { ...view }
      if (next.affix) {
        const lastAffix = this.visitedViews.reduce((acc, item, index) => (item.affix ? index : acc), -1)
        this.visitedViews.splice(lastAffix + 1, 0, next)
      } else {
        this.visitedViews.push(next)
      }
      persist(this.visitedViews)
      this.syncCache()
    },

    syncCache() {
      this.cachedViews = this.visitedViews
        .filter((view) => view.cacheName)
        .map((view) => view.cacheName)
    },

    isAffix(view) {
      return Boolean(view?.affix)
    },

    /** 关闭标签并返回应跳转的下一个路径（无需跳转时返回 null） */
    closeView(view) {
      const index = this.visitedViews.findIndex((item) => item.path === view.path)
      if (index === -1 || this.visitedViews[index].affix) return null

      this.visitedViews.splice(index, 1)
      persist(this.visitedViews)
      this.syncCache()

      const remaining = this.visitedViews
      return remaining.length ? remaining[Math.min(index, remaining.length - 1)].path : null
    },

    closeOthers(view) {
      this.visitedViews = this.visitedViews.filter(
        (item) => item.path === view.path || item.affix,
      )
      persist(this.visitedViews)
      this.syncCache()
    },

    /** 关闭全部可关闭标签，返回固定标签路径 */
    closeAll() {
      this.visitedViews = this.visitedViews.filter((view) => view.affix)
      persist(this.visitedViews)
      this.syncCache()
      return this.visitedViews[0]?.path || null
    },

    /** 自增刷新键，布局里的 :key 变化后组件会被强制重建 */
    refreshView(view) {
      const key = view.path
      this.refreshKeys[key] = (this.refreshKeys[key] || 0) + 1
    },

    clear() {
      this.visitedViews = freshAffixViews()
      this.cachedViews = []
      this.refreshKeys = {}
      removeKey(STORAGE_KEYS.visitedViews)
    },
  },
})
