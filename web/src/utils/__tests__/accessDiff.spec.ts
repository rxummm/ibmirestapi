import { describe, expect, it } from 'vitest'
import { capCode, capValue, computeAccessDiff } from '../accessDiff'

const NOW = Date.parse('2024-05-01T00:00:00Z')
const FUTURE = '2099-01-01T00:00:00Z'
const PAST = '2000-01-01T00:00:00Z'

function grant(
  subjectType: string,
  subjectId: string,
  menuKey: string,
  cap: string,
  extra: Record<string, unknown> = {},
) {
  return {
    SUBJECT_TYPE: subjectType,
    SUBJECT_ID: subjectId,
    MENU_KEY: menuKey,
    CAP: cap,
    STATUS: 'ACTIVE',
    EXPIRY_AT: null,
    ...extra,
  }
}

describe('accessDiff', () => {
  it('maps CAP values both ways', () => {
    expect(capValue('USE')).toBe(2)
    expect(capValue('view')).toBe(1)
    expect(capValue('NONE')).toBe(0)
    expect(capValue(undefined)).toBe(-1)
    expect(capCode(2)).toBe('USE')
    expect(capCode(1)).toBe('VIEW')
    expect(capCode(0)).toBe('NONE')
    expect(capCode(-1)).toBe('')
  })

  it('returns no rows without a subject', () => {
    expect(computeAccessDiff({ grants: [grant('USER', 'ALICE', 'm1', 'USE')] })).toEqual([])
  })

  it('flags a personal NONE that overrides a group grant', () => {
    const rows = computeAccessDiff({
      grants: [
        grant('GROUP', 'DEV', 'core.orders', 'USE'),
        grant('USER', 'ALICE', 'core.orders', 'NONE'),
      ],
      subjectType: 'USER',
      subjectId: 'ALICE',
      groupIds: ['DEV'],
      now: NOW,
    })

    expect(rows).toHaveLength(1)
    expect(rows[0]).toMatchObject({
      menuKey: 'core.orders',
      groupCap: 2,
      personalCap: 0,
      finalLevel: 0,
      override: true,
      extra: false,
    })
  })

  it('flags an extra personal grant above the group level', () => {
    const rows = computeAccessDiff({
      grants: [
        grant('GROUP', 'DEV', 'core.orders', 'VIEW'),
        grant('USER', 'ALICE', 'core.orders', 'USE'),
      ],
      subjectType: 'USER',
      subjectId: 'ALICE',
      groupIds: ['DEV'],
      now: NOW,
    })

    expect(rows[0]).toMatchObject({
      groupCap: 1,
      personalCap: 2,
      finalLevel: 2,
      override: false,
      extra: true,
    })
  })

  it('applies a personal wildcard NONE to every menu', () => {
    const rows = computeAccessDiff({
      grants: [
        grant('GROUP', 'DEV', 'core.orders', 'USE'),
        grant('GROUP', 'DEV', 'core.clients', 'VIEW'),
        grant('USER', 'ALICE', '*', 'NONE'),
      ],
      subjectType: 'USER',
      subjectId: 'ALICE',
      groupIds: ['DEV'],
      now: NOW,
    })

    expect(rows.map((row) => row.menuKey)).toEqual(['core.clients', 'core.orders', '*'])
    expect(rows[0]).toMatchObject({ finalLevel: 0, override: true })
    expect(rows[1]).toMatchObject({ finalLevel: 0, override: true })
  })

  it('counts EVERYONE grants in the final level', () => {
    const rows = computeAccessDiff({
      grants: [
        grant('EVERYONE', '*', 'core.orders', 'USE'),
        grant('USER', 'ALICE', 'core.orders', 'VIEW'),
      ],
      subjectType: 'USER',
      subjectId: 'ALICE',
      now: NOW,
    })

    expect(rows[0]).toMatchObject({ personalCap: 1, finalLevel: 2 })
  })

  it('counts EVERYONE grants addressed to the menu itself', () => {
    const rows = computeAccessDiff({
      grants: [
        grant('EVERYONE', 'core.orders', 'core.orders', 'USE'),
        grant('USER', 'ALICE', 'core.orders', 'VIEW'),
      ],
      subjectType: 'USER',
      subjectId: 'ALICE',
      now: NOW,
    })

    expect(rows[0]).toMatchObject({ personalCap: 1, finalLevel: 2 })
  })

  it('ignores revoked and expired grants', () => {
    const rows = computeAccessDiff({
      grants: [
        grant('GROUP', 'DEV', 'core.orders', 'USE', { STATUS: 'REVOKED' }),
        grant('GROUP', 'DEV', 'core.clients', 'USE', { EXPIRY_AT: PAST }),
        grant('USER', 'ALICE', 'core.orders', 'VIEW', { EXPIRY_AT: FUTURE }),
      ],
      subjectType: 'USER',
      subjectId: 'ALICE',
      groupIds: ['DEV'],
      now: NOW,
    })

    expect(rows).toHaveLength(1)
    expect(rows[0]).toMatchObject({ menuKey: 'core.orders', groupCap: -1, personalCap: 1 })
  })
})
