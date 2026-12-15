import http from './http'
import { unwrap } from './unwrap'
import type { AdminInfo } from '../types/api'
import type { components } from '@api-generated'

/** 生成类型里的管理员登录响应（accessToken / tokenType / expiresIn / username / serverId / scope）。 */
export type AdminLoginResponse = components['schemas']['AdminLoginResponse']

/**
 * 可登录服务器条目。后端返回 Map<String, String>，目前主要使用 serverId / description。
 */
export type AuthServer = Record<string, string>

export interface LoginPayload {
  serverId: string
  username: string
  password: string
}

/**
 * 管理员会话续期响应。
 *
 * 后端实现可能返回 accessToken + expiresIn（与登录一致），也可能直接给出
 * expiresAt；这里两种都兼容，字段缺失时由 auth store 保留原值。
 */
export interface AdminRefreshResult {
  accessToken?: string
  tokenType?: string
  expiresIn?: number | string
  expiresAt?: string | number
  username?: string
  serverId?: string
  scope?: string
}

/**
 * 登录响应：正常情况下是扁平的 AdminLoginResponse，兼容被包在 data 信封里的情况。
 *
 * 注意：OpenAPI 快照把 AdminLoginRequest.password 标成 string[]，实际运行时发送的是
 * 普通字符串，这里以运行结构为准。
 */
export type LoginResult = Partial<AdminLoginResponse> & { data?: Partial<AdminLoginResponse> }

/** 可登录的 IBM i 服务器列表（无需 token）。 */
export function fetchAuthServers(): Promise<AuthServer[]> {
  return http.get('/v1/admin/auth/servers').then((res) => unwrap<AuthServer[]>(res) ?? [])
}

/**
 * 管理员登录。
 * @returns 登录结果：accessToken、tokenType、expiresIn、username、serverId、scope
 */
export function login(payload: LoginPayload): Promise<LoginResult> {
  return http.post<LoginResult>('/v1/admin/auth/login', payload)
}

/** 当前管理员信息（Bearer）。 */
export function fetchMe(): Promise<AdminInfo> {
  return http.get('/v1/admin/auth/me').then((res) => unwrap<AdminInfo>(res))
}

/**
 * 管理员会话续期（Bearer）。返回新的 access token 与有效期。
 *
 * 与登录接口一样，兼容响应直接返回或包在 data 信封里的两种情况。
 */
export function refreshAdminSession(): Promise<AdminRefreshResult> {
  type RefreshResponse = AdminRefreshResult & { data?: AdminRefreshResult }
  return http.post<RefreshResponse>('/v1/admin/auth/refresh').then((res) => {
    const payload = res?.data ?? res
    return (payload ?? {}) as AdminRefreshResult
  })
}
