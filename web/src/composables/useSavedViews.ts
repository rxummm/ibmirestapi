import { ref, type Ref } from 'vue'
import { savedViewsKey } from '../constants/storageKeys'
import { readJson, writeJson } from '../utils/storage'

/** 保存的筛选视图。 */
export interface SavedView {
  id: string
  name: string
  query: Record<string, unknown>
  createdAt?: number
}

export interface UseSavedViewsOptions {
  page: string
  getQuery: () => Record<string, unknown>
  applyQuery: (query: Record<string, unknown>) => void
}

export interface UseSavedViews {
  views: Ref<SavedView[]>
  save: (name: unknown) => SavedView | null
  apply: (viewOrId: string | SavedView) => boolean
  remove: (viewOrId: string | SavedView | null | undefined) => void
}

let sequence = 0

function newId(): string {
  sequence += 1
  return `${Date.now().toString(36)}-${sequence.toString(36)}`
}

function normalize(saved: unknown): SavedView[] {
  if (!Array.isArray(saved)) return []
  const seen = new Set<string>()
  return saved.filter((view: unknown): view is SavedView => {
    if (!view || typeof view !== 'object') return false
    const candidate = view as { id?: unknown; name?: unknown; query?: unknown }
    if (typeof candidate.id !== 'string' || typeof candidate.name !== 'string') return false
    if (!candidate.query || typeof candidate.query !== 'object' || Array.isArray(candidate.query)) {
      return false
    }
    if (seen.has(candidate.id)) return false
    seen.add(candidate.id)
    return true
  })
}

/**
 * 按页面保存筛选视图（localStorage）。
 */
export function useSavedViews({
  page,
  getQuery,
  applyQuery,
}: UseSavedViewsOptions): UseSavedViews {
  const storageKey = savedViewsKey(page)
  const views = ref<SavedView[]>(normalize(readJson(storageKey, [])))

  function persist(): void {
    writeJson(storageKey, views.value)
  }

  /**
   * 保存当前筛选条件。同名视图会就地更新，避免下拉里出现重复项。
   */
  function save(name: unknown): SavedView | null {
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

    const view: SavedView = { id: newId(), name: trimmed, query, createdAt: Date.now() }
    views.value = [...views.value, view]
    persist()
    return view
  }

  /** 应用视图：把保存的 query 交回页面。 */
  function apply(viewOrId: string | SavedView): boolean {
    const view =
      typeof viewOrId === 'string'
        ? views.value.find((item) => item.id === viewOrId)
        : viewOrId
    if (!view) return false
    applyQuery({ ...view.query })
    return true
  }

  function remove(viewOrId: string | SavedView | null | undefined): void {
    const id = typeof viewOrId === 'string' ? viewOrId : viewOrId?.id
    if (!id) return
    views.value = views.value.filter((view) => view.id !== id)
    persist()
  }

  return { views, save, apply, remove }
}
