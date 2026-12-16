import { describe, expect, it } from 'vitest'
import {
  cellText,
  compactParams,
  flagValue,
  jobStatusType,
  matchesKeyword,
  normalizePage,
  pageParams,
  severityType,
  usagePercent,
} from '../ops'

describe('ops utils', () => {
  describe('compactParams', () => {
    it('drops empty values but keeps 0 and false', () => {
      expect(
        compactParams({
          jobUser: '',
          status: null,
          queue: undefined,
          severity: 0,
          page: 0,
          mirrored: false,
          size: 20,
        }),
      ).toEqual({ severity: 0, page: 0, mirrored: false, size: 20 })
    })
  })

  describe('pageParams', () => {
    it('clamps page and size into the backend range', () => {
      expect(pageParams(-3, 0)).toEqual({ page: 0, size: 20 })
      expect(pageParams('2', '50')).toEqual({ page: 2, size: 50 })
      expect(pageParams(1, 500)).toEqual({ page: 1, size: 100 })
      expect(pageParams(undefined, undefined)).toEqual({ page: 0, size: 20 })
    })
  })

  describe('normalizePage', () => {
    it('normalizes a backend page object', () => {
      expect(
        normalizePage<{ id: number }>(
          { content: [{ id: 1 }], page: 2, size: 10, totalElements: 42 },
          20,
        ),
      ).toEqual({ content: [{ id: 1 }], page: 2, size: 10, totalElements: 42 })
    })

    it('falls back safely for missing or invalid fields', () => {
      expect(normalizePage(null)).toEqual({
        content: [],
        page: 0,
        size: 20,
        totalElements: 0,
      })
      expect(normalizePage({ content: 'nope', page: -1, size: 0 }, 50)).toEqual({
        content: [],
        page: 0,
        size: 50,
        totalElements: 0,
      })
    })
  })

  describe('matchesKeyword', () => {
    const row = {
      AUTHORIZATION_NAME: 'QPGMR',
      TEXT_DESCRIPTION: 'Programmer',
      GROUP_PROFILE_NAME: 'QGPL',
    }

    it('matches case-insensitively across the given fields', () => {
      expect(matchesKeyword(row, ' qpg ', ['AUTHORIZATION_NAME'])).toBe(true)
      expect(matchesKeyword(row, 'PROGRAM', ['TEXT_DESCRIPTION'])).toBe(true)
      expect(matchesKeyword(row, 'qgpl', ['GROUP_PROFILE_NAME'])).toBe(true)
    })

    it('returns every row when the keyword is empty and none when nothing matches', () => {
      expect(matchesKeyword(row, '   ', ['AUTHORIZATION_NAME'])).toBe(true)
      expect(matchesKeyword(row, 'missing', ['AUTHORIZATION_NAME', 'TEXT_DESCRIPTION'])).toBe(false)
    })
  })

  describe('jobStatusType / severityType', () => {
    it('maps job statuses to tag types', () => {
      expect(jobStatusType('active')).toBe('success')
      expect(jobStatusType('MSGW')).toBe('danger')
      expect(jobStatusType('DSPW')).toBe('warning')
      expect(jobStatusType('CMD')).toBe('primary')
      expect(jobStatusType('JOBQ')).toBe('info')
      expect(jobStatusType(undefined)).toBe('info')
    })

    it('maps message severity thresholds to tag types', () => {
      expect(severityType(60)).toBe('danger')
      expect(severityType(40)).toBe('warning')
      expect(severityType('30')).toBe('primary')
      expect(severityType(10)).toBe('info')
      expect(severityType('n/a')).toBe('info')
    })
  })

  describe('usagePercent', () => {
    it('computes and clamps the percentage', () => {
      expect(usagePercent(50, 200)).toBe(25)
      expect(usagePercent(300, 200)).toBe(100)
      expect(usagePercent(-10, 200)).toBe(0)
      expect(usagePercent(10, 0)).toBe(0)
      expect(usagePercent('abc', 10)).toBe(0)
    })
  })

  describe('flagValue', () => {
    it('normalizes boolean-like backend values', () => {
      expect(flagValue(true)).toBe(true)
      expect(flagValue(1)).toBe(true)
      expect(flagValue('YES')).toBe(true)
      expect(flagValue('y')).toBe(true)
      expect(flagValue(false)).toBe(false)
      expect(flagValue(0)).toBe(false)
      expect(flagValue('NO')).toBe(false)
      expect(flagValue(null)).toBe(false)
    })
  })

  describe('cellText', () => {
    it('renders empty values as a dash', () => {
      expect(cellText(undefined)).toBe('-')
      expect(cellText(null)).toBe('-')
      expect(cellText('')).toBe('-')
      expect(cellText(0)).toBe('0')
      expect(cellText('ACTIVE')).toBe('ACTIVE')
    })
  })
})
