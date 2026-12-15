import http, { type HttpConfig } from './http'
import { unwrap } from './unwrap'
import type { ApiRow } from '../types/api'
import type { components } from '@api-generated'

type ClientCreateRequest = components['schemas']['ClientCreateRequest']

/** 新建 / 轮换密钥后的返回：secret 为明文，仅此一次。 */
export interface ClientSecret {
  clientId: string
  secret: string
}

export interface ClientUpdatePayload {
  scopes?: string[]
  servers?: string[]
  enabled?: boolean
}

/**
 * 管理端 OAuth 客户端列表（Bearer，需 ibmi.admin）。
 * secret 已由后端掩码为 secretMasked，接口不会返回明文。
 * @param config 额外的 Axios 配置（如取消信号）
 */
export function fetchClients(config: HttpConfig = {}): Promise<ApiRow[]> {
  return http.get('/v1/admin/clients', config).then((res) => unwrap<ApiRow[]>(res) ?? [])
}

/**
 * 新建客户端。返回的 secret 为明文，仅此一次。
 */
export function createClient(payload: ClientCreateRequest): Promise<ClientSecret | null> {
  return http
    .post<ClientSecret>('/v1/admin/clients', payload)
    .then((res) => unwrap<ClientSecret>(res))
}

/**
 * 修改客户端（按 clientId 定位）。
 */
export function updateClient(
  clientId: string,
  payload: ClientUpdatePayload,
): Promise<ApiRow | null> {
  return http
    .patch<ApiRow>(`/v1/admin/clients/${encodeURIComponent(clientId)}`, payload)
    .then((res) => unwrap<ApiRow>(res))
}

/**
 * 轮换密钥。返回新的明文 secret，仅此一次。
 */
export function rotateClientSecret(clientId: string): Promise<ClientSecret | null> {
  return http
    .post<ClientSecret>(`/v1/admin/clients/${encodeURIComponent(clientId)}/rotate-secret`)
    .then((res) => unwrap<ClientSecret>(res))
}

/** 禁用客户端（DELETE 的语义为禁用）。 */
export function disableClient(clientId: string): Promise<ApiRow | null> {
  return http
    .delete<ApiRow>(`/v1/admin/clients/${encodeURIComponent(clientId)}`)
    .then((res) => unwrap<ApiRow>(res))
}
