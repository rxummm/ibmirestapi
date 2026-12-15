import { describe, expect, it } from 'vitest'
import { MENU_ZONES, isKnownMenuZone, menuZoneCode, menuZoneOf } from '../menuZone'

describe('menuZone', () => {
  it('normalizes zone values', () => {
    expect(menuZoneCode(' public ')).toBe('PUBLIC')
    expect(menuZoneCode('Work')).toBe('WORK')
    expect(menuZoneCode(null)).toBe('')
  })

  it('reads camelCase and uppercase row fields', () => {
    expect(menuZoneOf({ zone: 'PUBLIC' })).toBe('PUBLIC')
    expect(menuZoneOf({ ZONE: 'ops' })).toBe('OPS')
    expect(menuZoneOf({})).toBe('')
  })

  it('recognizes the supported zones', () => {
    expect(MENU_ZONES).toEqual(['PUBLIC', 'WORK', 'OPS'])
    expect(isKnownMenuZone('work')).toBe(true)
    expect(isKnownMenuZone('OTHER')).toBe(false)
  })
})
