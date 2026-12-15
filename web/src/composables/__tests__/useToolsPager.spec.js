import { describe, expect, it } from 'vitest'
import { useToolsPager } from '../useToolsPager'

describe('useToolsPager', () => {
  it('resets to the first page when the library or table changes', () => {
    const { page, size, setPage, reset } = useToolsPager(20)

    setPage(3)
    expect(page.value).toBe(3)

    reset()
    expect(page.value).toBe(0)
    expect(size.value).toBe(20)
  })

  it('returns to the first page after changing the page size', () => {
    const { page, size, setPage, setSize } = useToolsPager()

    setPage(2)
    setSize(50)

    expect(size.value).toBe(50)
    expect(page.value).toBe(0)
  })

  it('ignores invalid page and size values', () => {
    const { page, size, setPage, setSize } = useToolsPager()

    setPage(-1)
    setSize(0)

    expect(page.value).toBe(0)
    expect(size.value).toBe(20)
  })
})
