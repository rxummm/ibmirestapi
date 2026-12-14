/**
 * 日期 / 时长格式化工具。
 * 页面只引用这些函数，避免在模板里散落格式化逻辑。
 */

/** 把后端返回的时间（ISO 字符串、毫秒/秒时间戳、数字字符串）格式化为本地时间。 */
export function formatDateTime(value, locale) {
  if (value === null || value === undefined || value === '') return ''

  let date
  if (typeof value === 'number' || /^\d+$/.test(String(value))) {
    let ms = Number(value)
    // 秒级时间戳（JWT / Instant 常见）转成毫秒
    if (ms < 1e12) ms *= 1000
    date = new Date(ms)
  } else {
    date = new Date(value)
  }

  if (Number.isNaN(date.getTime())) return String(value)
  return date.toLocaleString(locale)
}

/** 把 JWT 中秒级 exp / iat / nbf 格式化为本地时间。 */
export function formatEpochSeconds(value, locale) {
  const seconds = Number(value)
  if (!Number.isFinite(seconds)) return value === null || value === undefined ? '' : String(value)
  return new Date(seconds * 1000).toLocaleString(locale)
}

/** 把秒数格式化为 d HH:MM:SS（不足一天时省略天数）。 */
export function formatUptime(seconds) {
  const total = Math.max(0, Math.floor(Number(seconds) || 0))
  const days = Math.floor(total / 86400)
  const hours = Math.floor((total % 86400) / 3600)
  const minutes = Math.floor((total % 3600) / 60)
  const secs = total % 60
  const clock = [hours, minutes, secs].map((part) => String(part).padStart(2, '0')).join(':')
  return days > 0 ? `${days}d ${clock}` : clock
}

/** 审计详情：JSON 字符串 / 对象尽量缩进展示，普通字符串原样返回。 */
export function formatDetail(detail) {
  if (detail === null || detail === undefined || detail === '') return ''
  if (typeof detail === 'object') {
    try {
      return JSON.stringify(detail, null, 2)
    } catch {
      return String(detail)
    }
  }

  const text = String(detail)
  try {
    return JSON.stringify(JSON.parse(text), null, 2)
  } catch {
    return text
  }
}
