import http from './http'
import { unwrap } from './unwrap'

/**
 * 管理端 OAuth 客户端列表（Bearer，需 ibmi.admin）。
 * secret 已由后端掩码为 secretMasked，接口不会返回明文。
 * @param {{ signal?: AbortSignal }} [config] 额外的 Axios 配置（如取消信号）
 */
export function fetchClients(config = {}) {
  return http.get('/v1/admin/clients', config).then((res) => unwrap(res) ?? [])
}

/**
 * 新建客户端。返回的 secret 为明文，仅此一次。
 * @param {{ clientId: string, scopes: string[], servers: string[] }} payload
 * @returns {Promise<{ clientId: string, secret: string } | null>}
 */
export function createClient(payload) {
  return http.post('/v1/admin/clients', payload).then((res) => unwrap(res))
}

/**
 * 修改客户端（按 clientId 定位）。
 * @param {string} clientId
 * @param {{ scopes?: string[], servers?: string[], enabled?: boolean }} payload
 */
export function updateClient(clientId, payload) {
  return http
    .patch(`/v1/admin/clients/${encodeURIComponent(clientId)}`, payload)
    .then((res) => unwrap(res))
}

/**
 * 轮换密钥。返回新的明文 secret，仅此一次。
 * @returns {Promise<{ clientId: string, secret: string } | null>}
 */
export function rotateClientSecret(clientId) {
  return http
    .post(`/v1/admin/clients/${encodeURIComponent(clientId)}/rotate-secret`)
    .then((res) => unwrap(res))
}

/** 禁用客户端（DELETE 的语义为禁用）。 */
export function disableClient(clientId) {
  return http
    .delete(`/v1/admin/clients/${encodeURIComponent(clientId)}`)
    .then((res) => unwrap(res))
}
