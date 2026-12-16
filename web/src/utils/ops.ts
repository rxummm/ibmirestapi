import type { PageData } from '../types/api'
import type { TagType } from '../types/ui'

/**
 * 监控（ops）页面共用的纯函数：查询参数、分页归一化、关键字筛选与字段展示。
 *
 * 六个 ops 页面都直接消费 IBM i 的动态行（大写列名），
 * 把这些规则抽到这里可以保证行为一致，并单独写单元测试。
 */

/** 后端分页上限（与 OpsService.MAX_PAGE_SIZE 保持一致）。 */
export const OPS_MAX_PAGE_SIZE = 100

/** 去掉空字符串 / null / undefined，避免把空筛选发给后端；0 与 false 保留。 */
export function compactParams(params: Record<string, unknown>): Record<string, unknown> {
  const query: Record<string, unknown> = {}
  for (const [key, value] of Object.entries(params)) {
    if (value !== '' && value !== null && value !== undefined) query[key] = value
  }
  return query
}

/** 分页参数归一化：页码 0 起，每页条数限制在 [1, maxSize]。 */
export function pageParams(
  page: unknown,
  size: unknown,
  maxSize: number = OPS_MAX_PAGE_SIZE,
): { page: number; size: number } {
  const safePage = Math.max(0, Math.floor(Number(page) || 0))
  const safeSize = Math.min(Math.max(1, Math.floor(Number(size) || 20)), maxSize)
  return { page: safePage, size: safeSize }
}

/**
 * 把后端分页对象归一化成 PageData。
 * 字段缺失或类型不对时回退到安全默认值，页面不需要再做防御性判断。
 */
export function normalizePage<T>(payload: unknown, fallbackSize = 20): PageData<T> {
  const record = payload && typeof payload === 'object' ? (payload as Record<string, unknown>) : {}
  const content = Array.isArray(record.content) ? (record.content as T[]) : []
  const total = Number(record.totalElements)

  return {
    content,
    page: Math.max(0, Math.floor(Number(record.page) || 0)),
    size: Math.max(1, Math.floor(Number(record.size) || fallbackSize)),
    totalElements: Number.isFinite(total) ? Math.max(0, total) : content.length,
  }
}

/** 大小写不敏感的关键字匹配；关键字为空时返回 true（显示全部）。 */
export function matchesKeyword(
  row: Record<string, unknown>,
  keyword: string,
  fields: string[],
): boolean {
  const needle = keyword.trim().toLowerCase()
  if (!needle) return true
  return fields.some((field) =>
    String(row[field] ?? '')
      .toLowerCase()
      .includes(needle),
  )
}

/** 作业状态 → el-tag 语义类型。 */
export function jobStatusType(status: unknown): TagType {
  switch (String(status ?? '').toUpperCase()) {
    case 'ACTIVE':
      return 'success'
    case 'MSGW':
      return 'danger'
    case 'DSPW':
    case 'TIMW':
    case 'SELW':
      return 'warning'
    case 'CMD':
      return 'primary'
    default:
      return 'info'
  }
}

/** 消息严重级别 → el-tag 语义类型（>=50 错误、>=40 警告、>=30 提示）。 */
export function severityType(severity: unknown): TagType {
  const value = Number(severity)
  if (!Number.isFinite(value)) return 'info'
  if (value >= 50) return 'danger'
  if (value >= 40) return 'warning'
  if (value >= 30) return 'primary'
  return 'info'
}

/** 已用 / 总量的百分比（0-100）；总量无效时返回 0。 */
export function usagePercent(used: unknown, total: unknown): number {
  const usedValue = Number(used)
  const totalValue = Number(total)
  if (!Number.isFinite(usedValue) || !Number.isFinite(totalValue) || totalValue <= 0) return 0
  return Math.min(100, Math.max(0, Math.round((usedValue / totalValue) * 100)))
}

/** 把后端可能返回的布尔 / YES-NO / 1-0 标志归一化成布尔值。 */
export function flagValue(value: unknown): boolean {
  if (typeof value === 'boolean') return value
  if (typeof value === 'number') return value !== 0
  const text = String(value ?? '')
    .trim()
    .toUpperCase()
  return text === 'YES' || text === 'Y' || text === 'TRUE' || text === '1'
}

/** 动态字段的安全文本：空值显示 '-'，其余转成字符串。 */
export function cellText(value: unknown): string {
  if (value === null || value === undefined || value === '') return '-'
  return String(value)
}
