/**
 * 错误对象的统一收窄工具。
 *
 * Axios 抛出的错误是 unknown（strict 下 catch 变量为 unknown），
 * 页面只读取后端返回的 message / HTTP 状态，其余细节交给拦截器。
 */

/** 读取后端响应里的 message；不是期望的结构时返回空字符串。 */
export function responseErrorMessage(error: unknown): string {
  if (!error || typeof error !== 'object') return ''
  const response = (error as { response?: { data?: { message?: unknown } } }).response
  const message = response?.data?.message
  return typeof message === 'string' ? message : ''
}

/** 读取 Axios 错误里的 HTTP 状态码。 */
export function responseStatus(error: unknown): number | undefined {
  if (!error || typeof error !== 'object') return undefined
  const status = (error as { response?: { status?: unknown } }).response?.status
  return typeof status === 'number' ? status : undefined
}
