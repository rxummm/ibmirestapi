import { describe, expect, it } from 'vitest'
import type { AspRow, MemoryPoolRow } from '../../api/ops'
import {
  aspUsagePercent,
  averagePercent,
  clampPercent,
  cpuUsagePercent,
  hasOpsCapability,
  memoryPoolSlices,
  opsServerStatus,
  progressStatus,
  toNumber,
} from '../opsDashboard'

describe('opsDashboard utils', () => {
  describe('hasOpsCapability', () => {
    it('detects the ops capability case-insensitively', () => {
      expect(hasOpsCapability(['core', 'ops'])).toBe(true)
      expect(hasOpsCapability(['OPS'])).toBe(true)
      expect(hasOpsCapability([' ops '])).toBe(true)
      expect(hasOpsCapability(['core', 'orders'])).toBe(false)
      expect(hasOpsCapability(undefined)).toBe(false)
      expect(hasOpsCapability('ops')).toBe(false)
    })
  })

  describe('toNumber / clampPercent', () => {
    it('normalizes numeric fields and rejects empty or invalid values', () => {
      expect(toNumber(42)).toBe(42)
      expect(toNumber('42.5')).toBe(42.5)
      expect(toNumber(0)).toBe(0)
      expect(toNumber('')).toBeNull()
      expect(toNumber('   ')).toBeNull()
      expect(toNumber(null)).toBeNull()
      expect(toNumber(undefined)).toBeNull()
      expect(toNumber('n/a')).toBeNull()
    })

    it('rounds and clamps percentages into 0-100', () => {
      expect(clampPercent(42.6)).toBe(43)
      expect(clampPercent(-3)).toBe(0)
      expect(clampPercent(120)).toBe(100)
      expect(clampPercent('55')).toBe(55)
      expect(clampPercent(undefined)).toBeNull()
    })
  })

  describe('cpuUsagePercent', () => {
    it('parses the system status CPU field', () => {
      expect(cpuUsagePercent({ CPU_UTILIZATION_PERCENT: 37 })).toBe(37)
      expect(cpuUsagePercent({ CPU_UTILIZATION_PERCENT: '88.8' as unknown as number })).toBe(89)
      expect(cpuUsagePercent({ CPU_UTILIZATION_PERCENT: 140 })).toBe(100)
      expect(cpuUsagePercent({})).toBeNull()
      expect(cpuUsagePercent(null)).toBeNull()
    })
  })

  describe('aspUsagePercent', () => {
    const row = (capacity: unknown, used: unknown): AspRow => ({
      TOTAL_CAPACITY: capacity as number,
      TOTAL_USED: used as number,
    })

    it('averages the usage of every valid ASP', () => {
      // 25% 与 50% -> 37.5 -> 38
      expect(aspUsagePercent([row(100, 25), row(200, 100)])).toBe(38)
    })

    it('ignores missing or zero-capacity rows', () => {
      expect(aspUsagePercent([row(0, 10), row(undefined, 5), row(100, 50)])).toBe(50)
    })

    it('returns null when there is no usable ASP', () => {
      expect(aspUsagePercent([])).toBeNull()
      expect(aspUsagePercent(null)).toBeNull()
      expect(aspUsagePercent([row(0, 0)])).toBeNull()
    })
  })

  describe('averagePercent', () => {
    it('averages non-null values and falls back to 0', () => {
      expect(averagePercent([10, null, 20])).toBe(15)
      expect(averagePercent([100, 0])).toBe(50)
      expect(averagePercent([])).toBe(0)
      expect(averagePercent([null, null])).toBe(0)
    })
  })

  describe('progressStatus', () => {
    it('maps usage to progress semantics', () => {
      expect(progressStatus(20)).toBe('')
      expect(progressStatus(70)).toBe('warning')
      expect(progressStatus(89)).toBe('warning')
      expect(progressStatus(90)).toBe('exception')
      expect(progressStatus(null)).toBe('')
    })
  })

  describe('memoryPoolSlices', () => {
    const pool = (id: unknown, name: unknown, size: unknown): MemoryPoolRow => ({
      POOL_ID: id as number,
      POOL_NAME: name as string,
      CURRENT_SIZE: size as number,
    })

    it('aggregates by pool name and sorts descending', () => {
      expect(
        memoryPoolSlices([
          pool(1, '*SHRPOOL1', 100),
          pool(1, '*SHRPOOL1', 50),
          pool(2, '*SHRPOOL2', 400),
          pool(3, '*MACHINE', 200),
        ]),
      ).toEqual([
        { name: '*SHRPOOL2', value: 400 },
        { name: '*MACHINE', value: 200 },
        { name: '*SHRPOOL1', value: 150 },
      ])
    })

    it('falls back to the pool id and skips invalid sizes', () => {
      expect(
        memoryPoolSlices([
          pool(7, '', 10),
          pool(8, null, 0),
          pool(9, '*SHRPOOL1', 'n/a'),
          pool(undefined, null, 5),
        ]),
      ).toEqual([{ name: '#7', value: 10 }])
    })

    it('returns an empty list without pools', () => {
      expect(memoryPoolSlices(undefined)).toEqual([])
    })
  })

  describe('opsServerStatus', () => {
    it('marks unsupported, available and unavailable servers', () => {
      expect(opsServerStatus(false, 0)).toBe('unsupported')
      expect(opsServerStatus(true, 0)).toBe('unavailable')
      expect(opsServerStatus(true, 1)).toBe('available')
      expect(opsServerStatus(true, 4)).toBe('available')
    })
  })
})
