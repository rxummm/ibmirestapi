import { describe, expect, it } from 'vitest'
import { filterRows, normalizeTablePayload, toObjectRows } from '../tools'

describe('tools utils', () => {
  it('converts 2D rows into objects keyed by column index', () => {
    const rows = toObjectRows(
      ['ORDER_ID', 'STATUS'],
      [
        [1001, 'OPEN'],
        [1002, null],
      ],
    )

    expect(rows).toEqual([
      { '0': 1001, '1': 'OPEN' },
      { '0': 1002, '1': '' },
    ])
  })

  it('normalizes a table page result with columns and totals', () => {
    const result = normalizeTablePayload({
      columns: ['ID', 'NAME'],
      rows: [[1, 'ALICE']],
      page: 2,
      size: 50,
      totalElements: 101,
    })

    expect(result.columns.map((column) => column.label)).toEqual(['ID', 'NAME'])
    expect(result.rows[0]).toEqual({ '0': 1, '1': 'ALICE' })
    expect(result.page).toBe(2)
    expect(result.size).toBe(50)
    expect(result.totalElements).toBe(101)
  })

  it('filters loaded rows by any cell value', () => {
    const rows = [
      { '0': 'ALICE', '1': 'HK' },
      { '0': 'BOB', '1': 'CND' },
    ]

    expect(filterRows(rows, 'hk')).toEqual([rows[0]])
    expect(filterRows(rows, 'bob')).toEqual([rows[1]])
    expect(filterRows(rows, '')).toBe(rows)
    expect(filterRows(rows, 'missing')).toEqual([])
  })
})
