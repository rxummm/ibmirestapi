/**
 * 工具分组（数据浏览 / 通用查询 / 模块测试）共用的纯函数。
 *
 * 后端返回的表格数据可能是二维数组行（表数据查询）或对象数组
 * （订单 / 客户模块），这里统一归一化成 DataTable 需要的
 * { columns, rows, page, size, totalElements }。
 */

/** DataTable 列定义。 */
export interface ColumnDef {
  key: string
  label: string
  minWidth: number
  showOverflowTooltip: boolean
}

/** 归一化后的表格数据。 */
export interface NormalizedPayload {
  columns: ColumnDef[]
  rows: Record<string, unknown>[]
  page: number
  size: number
  totalElements: number
}

function toNumber(value: unknown): number | null {
  if (value === null || value === undefined || value === '') return null
  const number = Number(value)
  return Number.isFinite(number) ? number : null
}

/** 把未知值当作对象读取字段（后端行数据是动态列名）。 */
function asRecord(value: unknown): Record<string, unknown> {
  return value !== null && typeof value === 'object' && !Array.isArray(value)
    ? (value as Record<string, unknown>)
    : {}
}

/** 单元格转成可渲染的值：对象序列化为 JSON，null/undefined 显示为空。 */
export function cellToDisplay(value: unknown): unknown {
  if (value === null || value === undefined) return ''
  if (typeof value === 'object') {
    try {
      return JSON.stringify(value)
    } catch {
      return String(value)
    }
  }
  return value
}

/**
 * 二维数组行转对象行：列名只作为 label，key 使用列下标，避免重名列互相覆盖。
 */
export function toObjectRows(columns?: string[], rows?: unknown[]): Record<string, unknown>[] {
  const list = Array.isArray(rows) ? rows : []
  const width = Math.max(
    Array.isArray(columns) ? columns.length : 0,
    ...list.map((row) => (Array.isArray(row) ? row.length : 0)),
    0,
  )

  return list.map((row) => {
    const item: Record<string, unknown> = {}
    for (let index = 0; index < width; index += 1) {
      item[String(index)] = cellToDisplay(Array.isArray(row) ? row[index] : row)
    }
    return item
  })
}

function columnDef(key: string, label: string): ColumnDef {
  return { key, label, minWidth: 120, showOverflowTooltip: true }
}

function keysOf(list: readonly unknown[]): string[] {
  const keys: string[] = []
  for (const row of list.slice(0, 50)) {
    if (!row || typeof row !== 'object' || Array.isArray(row)) continue
    for (const key of Object.keys(row)) {
      if (!keys.includes(key)) keys.push(key)
    }
  }
  return keys
}

/**
 * 归一化表数据查询结果 { columns, rows, page, size, totalElements }。
 * rows 为二维数组时按列下标转成对象行；已经是对象行时直接使用。
 */
export function normalizeTablePayload(payload: unknown): NormalizedPayload {
  const source = asRecord(payload)
  const rawColumns: string[] = Array.isArray(source.columns) ? source.columns.map(String) : []
  const rawRows: unknown[] = Array.isArray(source.rows) ? source.rows : []
  const objectRows = rawRows.some(
    (row) => row !== null && typeof row === 'object' && !Array.isArray(row),
  )

  let columns: ColumnDef[]
  let rows: Record<string, unknown>[]
  if (objectRows) {
    columns = keysOf(rawRows).map((key) => columnDef(key, key))
    // 已确认是对象行；混合数据下非对象行包成 { value } 交给模板渲染。
    rows = rawRows.map((row) =>
      row !== null && typeof row === 'object' && !Array.isArray(row)
        ? (row as Record<string, unknown>)
        : { value: row },
    )
  } else {
    columns = rawColumns.map((label, index) => columnDef(String(index), label))
    rows = toObjectRows(rawColumns, rawRows)
  }

  return {
    columns,
    rows,
    page: toNumber(source.page) ?? 0,
    size: toNumber(source.size) ?? 20,
    totalElements: toNumber(source.totalElements) ?? rows.length,
  }
}

/**
 * 归一化模块列表（订单 / 客户）结果 { content, page, size, totalElements }。
 */
export function normalizeListPayload(payload: unknown): NormalizedPayload {
  const source = asRecord(payload)
  const list: unknown[] = Array.isArray(payload)
    ? payload
    : Array.isArray(source.content)
      ? source.content
      : Array.isArray(source.rows)
        ? source.rows
        : []

  return {
    columns: keysOf(list).map((key) => columnDef(key, key)),
    // 模块列表行都是后端对象行；非对象值包成 { value } 交给模板。
    rows: list.map((item) =>
      item !== null && typeof item === 'object' && !Array.isArray(item)
        ? (item as Record<string, unknown>)
        : { value: item },
    ),
    page: toNumber(source.page) ?? 0,
    size: toNumber(source.size) ?? 10,
    totalElements: toNumber(source.totalElements) ?? list.length,
  }
}

/** 在当前已加载的数据里做前端快速筛选（匹配任意单元格）。 */
export function filterRows(
  rows: Record<string, unknown>[] | null | undefined,
  keyword: unknown,
): Record<string, unknown>[] {
  const list = Array.isArray(rows) ? rows : []
  const text = String(keyword ?? '').trim().toLowerCase()
  if (!text) return list
  return list.filter((row) =>
    Object.values(row || {}).some((value) => String(value ?? '').toLowerCase().includes(text)),
  )
}

/** 服务器是否声明了某个能力（capabilities 可能是数组或逗号分隔字符串）。 */
export function hasCapability(server: unknown, capability: unknown): boolean {
  const wanted = String(capability ?? '').toLowerCase()
  if (!wanted) return false

  const raw = asRecord(server).capabilities
  const list: unknown[] = Array.isArray(raw)
    ? raw
    : typeof raw === 'string'
      ? raw.split(/[,\s]+/)
      : []

  return list.some((item) => String(item ?? '').toLowerCase() === wanted)
}

/**
 * 模块请求失败时归类：
 * - forbidden：403，需要授权
 * - unavailable：404 / MODULE_NOT_ENABLED_ON_SERVER，服务器没有该能力
 * - error：其他错误
 */
export function moduleErrorKind(error: unknown): 'forbidden' | 'unavailable' | 'error' {
  const response = asRecord(asRecord(error).response)
  const status = response.status
  const code = asRecord(response.data).code

  if (status === 403) return 'forbidden'
  if (code === 'MODULE_NOT_ENABLED_ON_SERVER') return 'unavailable'
  if (status === 404) return 'unavailable'
  return 'error'
}
