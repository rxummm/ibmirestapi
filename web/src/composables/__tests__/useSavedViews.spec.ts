import { beforeEach, describe, expect, it } from 'vitest'
import { useSavedViews } from '../useSavedViews'
import { savedViewsKey } from '../../constants/storageKeys'

function createViews(query: Record<string, unknown> = { client: 'c1' }) {
  const applied: Record<string, unknown>[] = []
  const store = useSavedViews({
    page: 'audit',
    getQuery: () => ({ ...query }),
    applyQuery: (value) => applied.push(value),
  })
  return { store, applied }
}

describe('useSavedViews', () => {
  beforeEach(() => {
    localStorage.clear()
  })

  it('saves, applies and deletes a view', () => {
    const { store, applied } = createViews({ client: 'c1', status: '400' })

    const view = store.save('Errors')
    expect(view).not.toBeNull()
    if (!view) throw new Error('view was not saved')
    expect(view.name).toBe('Errors')
    expect(store.views.value).toHaveLength(1)

    expect(store.apply(view.id)).toBe(true)
    expect(applied).toEqual([{ client: 'c1', status: '400' }])

    store.remove(view.id)
    expect(store.views.value).toHaveLength(0)
    expect(JSON.parse(localStorage.getItem(savedViewsKey('audit')) ?? 'null')).toEqual([])
  })

  it('updates a view with the same name instead of duplicating it', () => {
    const query = { client: 'c1' }
    const { store } = createViews(query)

    const first = store.save('Named')
    query.client = 'c2'
    const second = store.save('Named')

    expect(store.views.value).toHaveLength(1)
    if (!first || !second) throw new Error('views were not saved')
    expect(second.id).toBe(first.id)
    expect(store.views.value[0].query).toEqual({ client: 'c2' })
  })

  it('restores views from localStorage', () => {
    localStorage.setItem(
      savedViewsKey('audit'),
      JSON.stringify([{ id: 'v1', name: 'Saved', query: { status: '500' } }]),
    )
    const { store, applied } = createViews()

    expect(store.views.value).toHaveLength(1)
    store.apply('v1')
    expect(applied).toEqual([{ status: '500' }])
  })

  it('ignores malformed stored data', () => {
    localStorage.setItem(savedViewsKey('audit'), JSON.stringify([{ name: 'no id' }, null]))
    const { store } = createViews()
    expect(store.views.value).toEqual([])
  })

  it('rejects blank names', () => {
    const { store } = createViews()
    expect(store.save('   ')).toBeNull()
    expect(store.views.value).toHaveLength(0)
  })
})
