import { describe, expect, it } from 'vitest'
import {
  APPROVER_SCOPES,
  approverScopeCode,
  approverScopeOf,
  summarizeApproverScopes,
} from '../approverScope'

describe('approverScope', () => {
  it('normalizes known scopes and falls back to OTHER', () => {
    expect(approverScopeCode('primary')).toBe('PRIMARY')
    expect(approverScopeCode(' Fallback ')).toBe('FALLBACK')
    expect(approverScopeCode('')).toBe('OTHER')
    expect(approverScopeCode(null)).toBe('OTHER')
    expect(approverScopeCode('UNKNOWN')).toBe('OTHER')
  })

  it('reads camelCase and uppercase row fields', () => {
    expect(approverScopeOf({ approverScope: 'PRIMARY' })).toBe('PRIMARY')
    expect(approverScopeOf({ APPROVER_SCOPE: 'FALLBACK' })).toBe('FALLBACK')
    expect(approverScopeOf({})).toBe('OTHER')
  })

  it('summarizes rows per scope', () => {
    const counts = summarizeApproverScopes([
      { approverScope: 'PRIMARY' },
      { APPROVER_SCOPE: 'PRIMARY' },
      { approverScope: 'FALLBACK' },
      {},
      { approverScope: null },
    ])
    expect(counts).toEqual({ PRIMARY: 2, FALLBACK: 1, OTHER: 2 })
  })

  it('exposes the display order', () => {
    expect(APPROVER_SCOPES).toEqual(['PRIMARY', 'FALLBACK', 'OTHER'])
  })
})
