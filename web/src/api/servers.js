import http from './http'
import { unwrap } from './unwrap'

/** 当前 token 可访问的服务器列表（Bearer）。 */
export function fetchServers(config = {}) {
  return http.get('/v1/servers', config).then((res) => unwrap(res) ?? [])
}

/**
 * 管理端服务器配置列表（Bearer，需 ibmi.admin）。
 * 后端只返回 host / 默认库 / 能力 / 白名单等只读信息，永远不包含密码。
 * @param {{ signal?: AbortSignal }} [config] 额外的 Axios 配置（如取消信号）
 */
export function fetchAdminServers(config = {}) {
  return http.get('/v1/admin/servers', config).then((res) => unwrap(res) ?? [])
}

/**
 * 新建服务器配置（Bearer，需 ibmi.admin）。
 * @param {{ serverId: string, description?: string, host?: string, defaultLibrary?: string,
 *   mock?: boolean, poolSize?: number, capabilities?: string[], allowedTables?: string[],
 *   jdbcUrl?: string|null }} payload
 * @returns {Promise<{ restartRequired?: boolean } | null>}
 */
export function createAdminServer(payload) {
  return http.post('/v1/admin/servers', payload).then((res) => unwrap(res))
}

/**
 * 修改服务器配置（按 serverId 定位，只传需要修改的字段）。
 * @param {string} serverId
 * @param {{ description?: string, host?: string, defaultLibrary?: string, mock?: boolean,
 *   poolSize?: number, capabilities?: string[], allowedTables?: string[], jdbcUrl?: string|null }} payload
 * @returns {Promise<{ restartRequired?: boolean } | null>}
 */
export function updateAdminServer(serverId, payload) {
  return http
    .patch(`/v1/admin/servers/${encodeURIComponent(serverId)}`, payload)
    .then((res) => unwrap(res))
}

/**
 * 删除服务器配置。
 * @param {string} serverId
 * @returns {Promise<{ restartRequired?: boolean } | null>}
 */
export function deleteAdminServer(serverId) {
  return http
    .delete(`/v1/admin/servers/${encodeURIComponent(serverId)}`)
    .then((res) => unwrap(res))
}

/**
 * 重置目标用户在指定服务器上的密码（Bearer）。
 * @param {string} serverId
 * @param {string} username
 * @param {{ newPassword: string, confirmPassword: string, reason: string, forceChangeAtNextLogin: boolean }} payload
 */
export function resetPassword(serverId, username, payload) {
  return http.post(
    `/v1/admin/servers/${encodeURIComponent(serverId)}/users/${encodeURIComponent(username)}/password-reset`,
    payload,
  )
}
