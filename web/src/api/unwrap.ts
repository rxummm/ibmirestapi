import type { ApiEnvelope } from '../types/api'

/**
 * 后端成功响应通常是 { code, message, data } 的信封结构，
 * 登录接口则直接返回扁平对象。这里统一取出真正的数据。
 */
export function unwrap<T = unknown>(payload: unknown): T {
  if (
    payload &&
    typeof payload === 'object' &&
    !Array.isArray(payload) &&
    'code' in payload &&
    'data' in payload
  ) {
    return (payload as ApiEnvelope<T>).data
  }
  return payload as T
}
