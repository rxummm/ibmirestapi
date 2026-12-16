import type { AspRow, MemoryPoolRow, SystemStatusRow } from '../api/ops'
import { usagePercent } from './ops'

/**
 * 仪表盘运维汇总的纯函数：能力判断、字段解析、ASP 使用率与内存池分布。
 *
 * IBM i 的 SQL 服务返回大写动态列，值可能是数字、数字字符串或缺失，
 * 这里统一归一化，页面只消费安全的结果，并单独写单元测试。
 */

/** 单台服务器在仪表盘上的监控状态。 */
export type OpsServerStatus = 'available' | 'unavailable' | 'unsupported' | 'unknown'

/** 服务器能力里是否声明了 ops（大小写不敏感）。 */
export function hasOpsCapability(capabilities: unknown): boolean {
  const list = Array.isArray(capabilities) ? capabilities : []
  return list.some(
    (capability) =>
      String(capability ?? '')
        .trim()
        .toLowerCase() === 'ops',
  )
}

/** 数字字段归一化：空值 / 非数字返回 null，0 与负数原样保留。 */
export function toNumber(value: unknown): number | null {
  if (value === null || value === undefined) return null
  if (typeof value === 'string' && value.trim() === '') return null
  const number = Number(value)
  return Number.isFinite(number) ? number : null
}

/** 百分比归一化：四舍五入并夹在 0-100；非数字返回 null。 */
export function clampPercent(value: unknown): number | null {
  const number = toNumber(value)
  if (number === null) return null
  return Math.min(100, Math.max(0, Math.round(number)))
}

/** CPU 使用率（SYSTEM_STATUS_INFO.CPU_UTILIZATION_PERCENT）。 */
export function cpuUsagePercent(system: SystemStatusRow | null | undefined): number | null {
  return clampPercent(system?.CPU_UTILIZATION_PERCENT)
}

/**
 * ASP 平均使用率：只统计容量有效的 ASP，先算每个 ASP 的百分比再取平均。
 * 没有有效行时返回 null，页面显示 '-'。
 */
export function aspUsagePercent(rows: AspRow[] | null | undefined): number | null {
  const percents: number[] = []
  for (const row of Array.isArray(rows) ? rows : []) {
    const capacity = toNumber(row.TOTAL_CAPACITY)
    const used = toNumber(row.TOTAL_USED)
    if (capacity === null || used === null || capacity <= 0) continue
    percents.push(usagePercent(used, capacity))
  }
  if (!percents.length) return null
  return Math.round(percents.reduce((sum, value) => sum + value, 0) / percents.length)
}

/** 多个百分比的平均值：忽略 null，全部为空时返回 0。 */
export function averagePercent(values: Array<number | null>): number {
  const valid = values.filter((value): value is number => value !== null)
  if (!valid.length) return 0
  return Math.round(valid.reduce((sum, value) => sum + value, 0) / valid.length)
}

/** 进度条语义状态：>=90 异常、>=70 警告。 */
export function progressStatus(value: number | null): '' | 'warning' | 'exception' {
  if (value === null) return ''
  if (value >= 90) return 'exception'
  if (value >= 70) return 'warning'
  return ''
}

/** 内存池分布的切片。 */
export interface PoolSlice {
  name: string
  value: number
}

/**
 * 内存池分布：按池名聚合 CURRENT_SIZE（多台服务器同名池合并），
 * 忽略缺失 / 非正数，按大小降序。
 */
export function memoryPoolSlices(pools: MemoryPoolRow[] | null | undefined): PoolSlice[] {
  const totals = new Map<string, number>()
  for (const pool of Array.isArray(pools) ? pools : []) {
    const size = toNumber(pool.CURRENT_SIZE)
    if (size === null || size <= 0) continue
    const id = pool.POOL_ID
    const name = String(pool.POOL_NAME ?? '').trim() || (id === undefined ? '' : `#${String(id)}`)
    if (!name) continue
    totals.set(name, (totals.get(name) ?? 0) + size)
  }
  return [...totals.entries()]
    .map(([name, value]) => ({ name, value }))
    .sort((a, b) => b.value - a.value)
}

/**
 * 单台服务器的监控状态：不具备 ops 能力为“不支持”；
 * 四个接口至少一个成功为“可用”，全部失败为“不可用”。
 */
export function opsServerStatus(capable: boolean, fulfilled: number): OpsServerStatus {
  if (!capable) return 'unsupported'
  return fulfilled > 0 ? 'available' : 'unavailable'
}
