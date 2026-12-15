/**
 * 统一异步错误上报。
 *
 * 各处（window 全局、Axios 拦截器、ErrorBoundary）把 unknown 错误交给 reportError：
 * 统一收窄成结构化记录（route / status / message / traceId），做短时间去重后
 * 先写本地 console，再按需 POST 到 VITE_ERROR_REPORT_URL。
 *
 * 不依赖 Axios / Router，避免与 api/http.ts、router 形成循环引用。
 */

export interface ErrorContext {
  /** 错误来源，如 'window.error'、'unhandledrejection'、'axios'、'error-boundary'。 */
  source?: string
  /** 出错时的前端路由；缺省取当前 location。 */
  route?: string
  /** HTTP 状态码（Axios 错误可直接读取 response.status）。 */
  status?: number
  /** 后端链路 ID；缺省从响应头 / 响应体读取。 */
  traceId?: string
  /** 其他附加上下文（请求方法、URL 等），原样附在报告里。 */
  [key: string]: unknown
}

export interface ErrorReport {
  source: string
  route: string
  status?: number
  message: string
  traceId?: string
  stack?: string
  time: string
  /** source / route / status / message / traceId 之外的附加上下文。 */
  context?: Record<string, unknown>
}

/** 同一错误在窗口期内只上报一次，避免轮询 / 重复渲染刷屏。 */
const DEDUPE_WINDOW_MS = 30_000
const recent = new Map<string, number>()

const RESERVED_CONTEXT_KEYS = new Set(['source', 'route', 'status', 'traceId'])

function contextExtras(context: ErrorContext): Record<string, unknown> | undefined {
  const extras: Record<string, unknown> = {}
  for (const [key, value] of Object.entries(context)) {
    if (!RESERVED_CONTEXT_KEYS.has(key) && value !== undefined) extras[key] = value
  }
  return Object.keys(extras).length > 0 ? extras : undefined
}

function currentRoute(): string {
  if (typeof window === 'undefined' || !window.location) return ''
  return `${window.location.pathname}${window.location.search}`
}

function messageOf(error: unknown): string {
  if (typeof error === 'string' && error) return error
  if (error && typeof error === 'object') {
    const record = error as {
      message?: unknown
      response?: { data?: { message?: unknown } }
    }
    const backend = record.response?.data?.message
    if (typeof backend === 'string' && backend) return backend
    if (typeof record.message === 'string' && record.message) return record.message
  }
  try {
    return JSON.stringify(error) ?? String(error)
  } catch {
    return String(error)
  }
}

function statusOf(error: unknown, context: ErrorContext): number | undefined {
  if (typeof context.status === 'number') return context.status
  if (!error || typeof error !== 'object') return undefined
  const status = (error as { response?: { status?: unknown } }).response?.status
  return typeof status === 'number' ? status : undefined
}

function traceIdOf(error: unknown, context: ErrorContext): string | undefined {
  if (typeof context.traceId === 'string' && context.traceId) return context.traceId
  if (!error || typeof error !== 'object') return undefined
  const record = error as {
    traceId?: unknown
    response?: {
      headers?: Record<string, unknown>
      data?: { traceId?: unknown }
    }
  }
  const headers = record.response?.headers ?? {}
  const fromHeader = headers['x-trace-id'] ?? headers['X-Trace-Id']
  if (typeof fromHeader === 'string' && fromHeader) return fromHeader
  const fromBody = record.response?.data?.traceId
  if (typeof fromBody === 'string' && fromBody) return fromBody
  return typeof record.traceId === 'string' && record.traceId ? record.traceId : undefined
}

function stackOf(error: unknown): string | undefined {
  if (error && typeof error === 'object') {
    const stack = (error as { stack?: unknown }).stack
    if (typeof stack === 'string' && stack) return stack
  }
  return undefined
}

function dedupeKey(report: ErrorReport): string {
  return [report.source, report.status ?? '', report.route, report.message].join('|')
}

/** 返回 true 表示是窗口期内的重复错误，应丢弃。 */
function isDuplicate(key: string): boolean {
  const now = Date.now()
  for (const [existing, timestamp] of recent) {
    if (now - timestamp > DEDUPE_WINDOW_MS) recent.delete(existing)
  }
  const last = recent.get(key)
  if (last !== undefined && now - last < DEDUPE_WINDOW_MS) return true
  recent.set(key, now)
  return false
}

function reportUrl(): string {
  const url = import.meta.env.VITE_ERROR_REPORT_URL
  return typeof url === 'string' ? url.trim() : ''
}

function sendToBackend(report: ErrorReport): void {
  const url = reportUrl()
  if (!url || typeof fetch !== 'function') return
  void fetch(url, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(report),
    keepalive: true,
  }).catch(() => {
    // 上报失败不能再抛错，否则会再次进入 unhandledrejection。
  })
}

/**
 * 上报一个错误。
 *
 * @returns 记录并上报时返回结构化报告；判定为重复错误时返回 undefined。
 */
export function reportError(error: unknown, context: ErrorContext = {}): ErrorReport | undefined {
  const report: ErrorReport = {
    source: context.source || 'unknown',
    route: context.route || currentRoute(),
    status: statusOf(error, context),
    message: messageOf(error),
    traceId: traceIdOf(error, context),
    stack: stackOf(error),
    time: new Date().toISOString(),
    context: contextExtras(context),
  }

  if (isDuplicate(dedupeKey(report))) return undefined

  console.error('[errorReporter]', report)
  sendToBackend(report)
  return report
}
