import http from './http'
import { unwrap } from './unwrap'
import type { ApiRow } from '../types/api'
import type { components } from '@api-generated'

type ServerUpsertRequest = components['schemas']['ServerUpsertRequest']

/** 服务端配置变更后的提示：是否需要重启。 */
export interface RestartResult {
  restartRequired?: boolean
}

/** 修改服务器配置时不带 serverId（由路径参数定位）。 */
export type ServerUpdatePayload = Omit<Partial<ServerUpsertRequest>, 'serverId'>

/** 当前 token 可访问的服务器列表（Bearer）。 */
export function fetchServers(config = {}): Promise<ApiRow[]> {
  return http.get('/v1/servers', config).then((res) => unwrap<ApiRow[]>(res) ?? [])
}

/**
 * 管理端服务器配置列表（Bearer，需 ibmi.admin）。
 * 后端只返回 host / 默认库 / 能力 / 白名单等只读信息，永远不包含密码。
 * @param config 额外的 Axios 配置（如取消信号）
 */
export function fetchAdminServers(config = {}): Promise<ApiRow[]> {
  return http.get('/v1/admin/servers', config).then((res) => unwrap<ApiRow[]>(res) ?? [])
}

/**
 * 新建服务器配置（Bearer，需 ibmi.admin）。
 */
export function createAdminServer(
  payload: ServerUpsertRequest,
): Promise<RestartResult | null> {
  return http
    .post<RestartResult>('/v1/admin/servers', payload)
    .then((res) => unwrap<RestartResult>(res))
}

/**
 * 修改服务器配置（按 serverId 定位，只传需要修改的字段）。
 */
export function updateAdminServer(
  serverId: string,
  payload: ServerUpdatePayload,
): Promise<RestartResult | null> {
  return http
    .patch<RestartResult>(`/v1/admin/servers/${encodeURIComponent(serverId)}`, payload)
    .then((res) => unwrap<RestartResult>(res))
}

/**
 * 删除服务器配置。
 */
export function deleteAdminServer(serverId: string): Promise<RestartResult | null> {
  return http
    .delete<RestartResult>(`/v1/admin/servers/${encodeURIComponent(serverId)}`)
    .then((res) => unwrap<RestartResult>(res))
}

export interface PasswordResetPayload {
  newPassword: string
  confirmPassword: string
  reason: string
  forceChangeAtNextLogin: boolean
}

/**
 * 重置目标用户在指定服务器上的密码（Bearer）。
 *
 * 注意：OpenAPI 快照把 newPassword / confirmPassword 标成 string[]，
 * 实际运行时是字符串，这里以运行结构为准。
 */
export function resetPassword(
  serverId: string,
  username: string,
  payload: PasswordResetPayload,
): Promise<unknown> {
  return http.post(
    `/v1/admin/servers/${encodeURIComponent(serverId)}/users/${encodeURIComponent(username)}/password-reset`,
    payload,
  )
}
