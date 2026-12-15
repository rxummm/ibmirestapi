/**
 * 判断 Axios 请求是否因 AbortController 被主动取消。
 * 取消不是业务错误：调用方应当直接忽略，不展示错误提示。
 */
export function isCanceled(error: unknown): boolean {
  if (!error || typeof error !== 'object') return false
  const { code, name } = error as { code?: unknown; name?: unknown }
  return code === 'ERR_CANCELED' || name === 'CanceledError' || name === 'AbortError'
}
