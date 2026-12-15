import { ref } from 'vue'
import { savedViewsKey } from '../constants/storageKeys'
import { readJson, writeJson } from '../utils/storage'

let sequence = 0

function newId() {
  sequence += 1
  return `${Date.now().toString(36)}-${sequence.toString(36)}`
}

function normalize(saved) {
  if (!Array.isArray(saved)) return []
  const seen = new Set()
  return saved.filter((view) => {
    if (!view || typeof view.id !== 'string' || typeof view.name !== 'string') return false
    if (!view.query || typeof view.query !== 'object' || Array.isArray(view.query)) return false
    if (seen.has(view.id)) return false
    seen.add(view.id)
    return true
  })
}

/**
 * 按页面保存筛选视图（localStorage）。
 *
 * @param {{
 *   page: string,
 *   getQuery: () => Record<string, unknown>,
 *   applyQuery: (query: Record<string, unknown>) => void,
 * }} options
 */
export function useSavedViews({ page, getQuery, applyQuery }) {
  const storageKey = savedViewsKey(page)
  const views = ref(normalize(readJson(storageKey, [])))

  function persist() {
    writeJson(storageKey, views.value)
  }

  /**
   * 保存当前筛选条件。同名视图会就地更新，避免下拉里出现重复项。
   * @returns {{ id: string, name: string, query: Record<string, unknown> } | null}
   */
  function save(name) {
    const trimmed = String(name || '').trim()
    if (!trimmed) return null

    const query = { ...getQuery() }
    const existing = views.value.find((view) => view.name === trimmed)
    if (existing) {
      existing.query = query
      views.value = [...views.value]
      persist()
      return existing
    }

    const view = { id: newId(), name: trimmed, query, createdAt: Date.now() }
    views.value = [...views.value, view]
    persist()
    return view
  }

  /** 应用视图：把保存的 query 交回页面。 */
  function apply(viewOrId) {
    const view =
      typeof viewOrId === 'string'
        ? views.value.find((item) => item.id === viewOrId)
        : viewOrId
    if (!view) return false
    applyQuery({ ...view.query })
    return true
  }

  function remove(viewOrId) {
    const id = typeof viewOrId === 'string' ? viewOrId : viewOrId?.id
    if (!id) return
    views.value = views.value.filter((view) => view.id !== id)
    persist()
  }

  return { views, save, apply, remove }
}
