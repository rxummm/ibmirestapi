/**
 * 工具分组（数据浏览 / 通用查询 / 模块测试）共用的纯函数。
 *
 * 后端返回的表格数据可能是二维数组行（表数据查询）或对象数组
 * （订单 / 客户模块），这里统一归一化成 DataTable 需要的
 * { columns, rows, page, size, totalElements }。
 */

function toNumber(value) {
  if (value === null || value === undefined || value === '') return null
  const number = Number(value)
  return Number.isFinite(number) ? number : null
}

/** 单元格转成可渲染的值：对象序列化为 JSON，null/undefined 显示为空。 */
export function cellToDisplay(value) {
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
 * @param {string[]} columns 列名
 * @param {Array<Array<unknown>>} rows 二维数组行
 * @returns {Array<Record<string, unknown>>}
 */
export function toObjectRows(columns, rows) {
  const list = Array.isArray(rows) ? rows : []
  const width = Math.max(
    Array.isArray(columns) ? columns.length : 0,
    ...list.map((row) => (Array.isArray(row) ? row.length : 0)),
    0,
  )

  return list.map((row) => {
    const item = {}
    for (let index = 0; index < width; index += 1) {
      item[String(index)] = cellToDisplay(Array.isArray(row) ? row[index] : row)
    }
    return item
  })
}

function columnDef(key, label) {
  return { key, label, minWidth: 120, showOverflowTooltip: true }
}

function keysOf(list) {
  const keys = []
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
export function normalizeTablePayload(payload) {
  const rawColumns = Array.isArray(payload?.columns) ? payload.columns.map(String) : []
  const rawRows = Array.isArray(payload?.rows) ? payload.rows : []
  const objectRows = rawRows.some(
    (row) => row !== null && typeof row === 'object' && !Array.isArray(row),
  )

  let columns
  let rows
  if (objectRows) {
    columns = keysOf(rawRows).map((key) => columnDef(key, key))
    rows = rawRows
  } else {
    columns = rawColumns.map((label, index) => columnDef(String(index), label))
    rows = toObjectRows(rawColumns, rawRows)
  }

  return {
    columns,
    rows,
    page: toNumber(payload?.page) ?? 0,
    size: toNumber(payload?.size) ?? 20,
    totalElements: toNumber(payload?.totalElements) ?? rows.length,
  }
}

/**
 * 归一化模块列表（订单 / 客户）结果 { content, page, size, totalElements }。
 */
export function normalizeListPayload(payload) {
  const list = Array.isArray(payload)
    ? payload
    : Array.isArray(payload?.content)
      ? payload.content
      : Array.isArray(payload?.rows)
        ? payload.rows
        : []

  return {
    columns: keysOf(list).map((key) => columnDef(key, key)),
    rows: list,
    page: toNumber(payload?.page) ?? 0,
    size: toNumber(payload?.size) ?? 10,
    totalElements: toNumber(payload?.totalElements) ?? list.length,
  }
}

/** 在当前已加载的数据里做前端快速筛选（匹配任意单元格）。 */
export function filterRows(rows, keyword) {
  const list = Array.isArray(rows) ? rows : []
  const text = String(keyword ?? '').trim().toLowerCase()
  if (!text) return list
  return list.filter((row) =>
    Object.values(row || {}).some((value) =>
      String(value ?? '').toLowerCase().includes(text),
    ),
  )
}

/** 服务器是否声明了某个能力（capabilities 可能是数组或逗号分隔字符串）。 */
export function hasCapability(server, capability) {
  const wanted = String(capability ?? '').toLowerCase()
  if (!wanted) return false

  const raw = server?.capabilities
  const list = Array.isArray(raw)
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
export function moduleErrorKind(error) {
  const status = error?.response?.status
  const code = error?.response?.data?.code

  if (status === 403) return 'forbidden'
  if (code === 'MODULE_NOT_ENABLED_ON_SERVER') return 'unavailable'
  if (status === 404) return 'unavailable'
  return 'error'
}
