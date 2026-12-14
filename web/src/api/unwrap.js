/**
 * 后端成功响应通常是 { code, message, data } 的信封结构，
 * 登录接口则直接返回扁平对象。这里统一取出真正的数据。
 */
export function unwrap(payload) {
  if (
    payload &&
    typeof payload === 'object' &&
    !Array.isArray(payload) &&
    'code' in payload &&
    'data' in payload
  ) {
    return payload.data
  }
  return payload
}
