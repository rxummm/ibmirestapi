import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { reportError } from '../errorReporter'

function axiosLikeError(message: string, status: number, headers: Record<string, string> = {}) {
  return Object.assign(new Error(message), {
    response: {
      status,
      headers,
      data: { message: `backend: ${message}`, traceId: 'trace-from-body' },
    },
    config: { method: 'get', url: '/v1/audit' },
  })
}

describe('errorReporter', () => {
  let consoleError: ReturnType<typeof vi.spyOn>

  beforeEach(() => {
    consoleError = vi.spyOn(console, 'error').mockImplementation(() => {})
  })

  afterEach(() => {
    consoleError.mockRestore()
    vi.unstubAllEnvs()
    vi.unstubAllGlobals()
  })

  it('builds a structured report from an Axios-like error', () => {
    const error = axiosLikeError('kaboom', 500, { 'x-trace-id': 'trace-header' })

    const report = reportError(error, {
      source: 'axios',
      route: '/admin/audit',
      request: { method: 'get', url: '/v1/audit' },
    })

    expect(report).toMatchObject({
      source: 'axios',
      route: '/admin/audit',
      status: 500,
      message: 'backend: kaboom',
      traceId: 'trace-header',
    })
    expect(report?.stack).toContain('kaboom')
    expect(report?.time).toMatch(/^\d{4}-\d{2}-\d{2}T/)
    expect(report?.context).toEqual({ request: { method: 'get', url: '/v1/audit' } })
    expect(consoleError).toHaveBeenCalledTimes(1)
  })

  it('falls back to the response body traceId and current route', () => {
    const report = reportError(axiosLikeError('no-header', 503), { source: 'axios' })

    expect(report?.traceId).toBe('trace-from-body')
    expect(report?.route).toBe(`${window.location.pathname}${window.location.search}`)
  })

  it('deduplicates identical reports within the window', () => {
    const error = axiosLikeError('duplicate-me', 500)

    const first = reportError(error, { source: 'axios', route: '/admin/audit' })
    const second = reportError(error, { source: 'axios', route: '/admin/audit' })

    expect(first).toBeDefined()
    expect(second).toBeUndefined()
    expect(consoleError).toHaveBeenCalledTimes(1)
  })

  it('only logs locally when VITE_ERROR_REPORT_URL is not configured', () => {
    const fetchMock = vi.fn()
    vi.stubGlobal('fetch', fetchMock)

    const report = reportError(new Error('local-only'), { source: 'window.error' })

    expect(report).toBeDefined()
    expect(fetchMock).not.toHaveBeenCalled()
    expect(consoleError).toHaveBeenCalledTimes(1)
  })

  it('POSTs the report when VITE_ERROR_REPORT_URL is configured', () => {
    vi.stubEnv('VITE_ERROR_REPORT_URL', 'https://errors.example.test/collect')
    const fetchMock = vi.fn().mockResolvedValue({ ok: true })
    vi.stubGlobal('fetch', fetchMock)

    reportError(new Error('remote-report'), { source: 'unhandledrejection', route: '/admin/x' })

    expect(fetchMock).toHaveBeenCalledTimes(1)
    const [url, init] = fetchMock.mock.calls[0]
    expect(url).toBe('https://errors.example.test/collect')
    expect(init?.method).toBe('POST')
    expect(JSON.parse(String(init?.body))).toMatchObject({
      source: 'unhandledrejection',
      route: '/admin/x',
      message: 'remote-report',
    })
  })

  it('accepts plain strings and unknown values', () => {
    expect(reportError('plain message', { source: 'window.error' })?.message).toBe('plain message')
    expect(reportError({ any: 'shape' }, { source: 'unknown' })?.message).toContain('any')
  })
})
