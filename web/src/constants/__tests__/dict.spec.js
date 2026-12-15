import { describe, expect, it } from 'vitest'
import { DICTS, dictOptions } from '../dict'

describe('dict', () => {
  it('returns the declared options by name', () => {
    expect(dictOptions('ORDER_STATUS')).toEqual(DICTS.ORDER_STATUS)
  })

  it('returns an empty array for unknown names', () => {
    expect(dictOptions('NOT_A_DICT')).toEqual([])
    expect(dictOptions(undefined)).toEqual([])
  })

  it('keeps order status values unique and fully described', () => {
    const options = DICTS.ORDER_STATUS
    expect(options.length).toBeGreaterThan(0)

    const values = options.map((item) => item.value)
    expect(new Set(values).size).toBe(values.length)

    for (const item of options) {
      expect(item.value).toBeTruthy()
      expect(item.labelKey).toMatch(/^orders\.statusValue\./)
      expect(['primary', 'success', 'info', 'warning', 'danger']).toContain(item.type)
    }
  })
})
