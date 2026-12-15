import http from './http'
import { unwrap } from './unwrap'

/**
 * 当前登录用户的偏好设置。
 *
 * 后端接口：GET/PUT /api/v1/user/preferences
 * 请求体：{ preferences: { theme, themeColor, locale, tableDensity } }
 * 响应体：与请求体相同结构。
 *
 * 偏好同步属于后台行为：失败时不弹全局错误提示，由调用方静默回退到 localStorage。
 */
export function fetchUserPreferences() {
  return http.get('/v1/user/preferences', { silent: true }).then((res) => unwrap(res) ?? {})
}

export function saveUserPreferences(preferences) {
  return http
    .put('/v1/user/preferences', { preferences }, { silent: true })
    .then((res) => unwrap(res) ?? {})
}

/** 开始绑定两步验证，返回 secret 与 otpauth URL。 */
export function enrollMfa() {
  return http.post('/v1/user/mfa/enroll').then((res) => unwrap(res) ?? {})
}

/** 用 6 位验证码确认绑定。 */
export function verifyMfa(code) {
  return http.post('/v1/user/mfa/verify', { code }).then((res) => unwrap(res) ?? {})
}

/** 关闭两步验证，需要当前 6 位验证码。 */
export function disableMfa(code) {
  return http.post('/v1/user/mfa/disable', { code }).then((res) => unwrap(res) ?? {})
}
