/**
 * 日期 / 数字格式化工具。
 * 页面只引用这些函数，避免在模板里散落格式化逻辑。
 *
 * 所有格式化统一走 Intl（DateTimeFormat / NumberFormat），
 * locale 默认取当前 i18n 语言。
 */
import { currentLocale } from '../i18n'

/** 可接受的语言入参：语言字符串、i18n 的 locale ref 或空值。 */
export type LocaleInput = string | { value: string } | null | undefined

/** 接受语言字符串、i18n 的 locale ref 或空值，统一解析成 BCP 47 语言标签。 */
function resolveLocale(locale?: LocaleInput): string {
  if (typeof locale === 'string' && locale) return locale
  if (locale && typeof locale === 'object' && typeof locale.value === 'string') {
    return locale.value
  }
  return currentLocale()
}

/** 把后端返回的时间（ISO 字符串、毫秒/秒时间戳、数字字符串）解析为 Date。 */
function toDate(value: string | number | Date): Date {
  if (value instanceof Date) return value
  if (typeof value === 'number' || /^\d+$/.test(String(value))) {
    let ms = Number(value)
    // 秒级时间戳（JWT / Instant 常见）转成毫秒
    if (ms < 1e12) ms *= 1000
    return new Date(ms)
  }
  return new Date(value)
}

const DATE_TIME_OPTIONS: Intl.DateTimeFormatOptions = {
  dateStyle: 'medium',
  timeStyle: 'medium',
}

/** 把后端返回的时间格式化为本地时间。 */
export function formatDateTime(value: unknown, locale?: LocaleInput): string {
  if (value === null || value === undefined || value === '') return ''

  const date = toDate(value as string | number | Date)
  if (Number.isNaN(date.getTime())) return String(value)
  return new Intl.DateTimeFormat(resolveLocale(locale), DATE_TIME_OPTIONS).format(date)
}

/** 把 JWT 中秒级 exp / iat / nbf 格式化为本地时间。 */
export function formatEpochSeconds(value: unknown, locale?: LocaleInput): string {
  const seconds = Number(value)
  if (!Number.isFinite(seconds)) return value === null || value === undefined ? '' : String(value)
  return new Intl.DateTimeFormat(resolveLocale(locale), DATE_TIME_OPTIONS).format(
    new Date(seconds * 1000),
  )
}

/** 用 Intl.NumberFormat 格式化数字；无法解析时原样返回。 */
export function formatNumber(
  value: unknown,
  options: Intl.NumberFormatOptions = {},
  locale?: LocaleInput,
): string {
  if (value === null || value === undefined || value === '') return ''
  const number = Number(value)
  if (!Number.isFinite(number)) return String(value)
  return new Intl.NumberFormat(resolveLocale(locale), options).format(number)
}

/** 把秒数格式化为 d HH:MM:SS（不足一天时省略天数）。 */
export function formatUptime(seconds: unknown): string {
  const total = Math.max(0, Math.floor(Number(seconds) || 0))
  const days = Math.floor(total / 86400)
  const hours = Math.floor((total % 86400) / 3600)
  const minutes = Math.floor((total % 3600) / 60)
  const secs = total % 60
  const clock = [hours, minutes, secs].map((part) => String(part).padStart(2, '0')).join(':')
  return days > 0 ? `${days}d ${clock}` : clock
}

/** 审计详情：JSON 字符串 / 对象尽量缩进展示，普通字符串原样返回。 */
export function formatDetail(detail: unknown): string {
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
