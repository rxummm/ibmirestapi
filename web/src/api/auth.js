import http from './http'
import { unwrap } from './unwrap'

/** 可登录的 IBM i 服务器列表（无需 token）。 */
export function fetchAuthServers() {
  return http.get('/v1/admin/auth/servers').then((res) => unwrap(res) ?? [])
}

/**
 * 管理员登录。
 * @param {{ serverId: string, username: string, password: string }} payload
 * @returns 登录结果：accessToken、tokenType、expiresIn、username、serverId、scope
 */
export function login(payload) {
  return http.post('/v1/admin/auth/login', payload)
}

/** 当前管理员信息（Bearer）。 */
export function fetchMe() {
  return http.get('/v1/admin/auth/me').then((res) => unwrap(res))
}
