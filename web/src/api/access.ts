import http from './http'
import { unwrap } from './unwrap'
import type { ApiRow } from '../types/api'

export type AccessZone = 'PUBLIC' | 'WORK' | 'OPS' | (string & {})

export interface AccessMenuPayload {
  menuKey?: string
  parentKey?: string | null
  titleKey?: string
  path?: string | null
  icon?: string | null
  sortNo?: number
  zone?: AccessZone | null
}

/**
 * 菜单树节点：管理视图包含 level=0 的隐藏节点。
 * 生成类型里的 MenuNode 没有 children（快照略旧），这里以运行结构为准。
 */
export interface AccessMenuNode {
  menuKey: string
  titleKey?: string
  path?: string | null
  icon?: string | null
  level?: number
  zone?: string
  sortNo?: number
  parentKey?: string | null
  children?: AccessMenuNode[]
}

export interface AccessApproverPayload {
  scopeType: 'ALL' | 'ZONE' | 'GROUP' | (string & {})
  scopeId?: string
  username: string
  remark?: string
}

export interface AccessGrantPayload {
  subjectType: 'USER' | 'GROUP' | 'EVERYONE' | (string & {})
  subjectId: string
  menuKey: string
  cap: 'USE' | 'VIEW' | 'NONE' | (string & {})
  reason: string
  expiryAt?: string
}

export interface BatchAccessGrantPayload {
  subjectType: 'USER' | 'GROUP' | 'EVERYONE' | (string & {})
  subjectIds: string[]
  menuKeys: string[]
  cap: 'USE' | 'VIEW' | 'NONE' | (string & {})
  reason: string
  expiryAt?: string
}

/** 管理端菜单树（Bearer，需 ibmi.admin）。 */
export function fetchAccessMenus(): Promise<AccessMenuNode[]> {
  return http.get('/v1/admin/access/menus').then((res) => unwrap<AccessMenuNode[]>(res) ?? [])
}

/**
 * 新增菜单定义。
 * zone 默认 WORK；父子菜单必须同 ZONE，OPS 仅保留给运维菜单。
 */
export function createAccessMenu(payload: AccessMenuPayload): Promise<ApiRow | null> {
  return http.post<ApiRow>('/v1/admin/access/menus', payload).then((res) => unwrap<ApiRow>(res))
}

/**
 * 修改菜单定义（按 menuKey 定位）。
 */
export function updateAccessMenu(
  menuKey: string,
  payload: AccessMenuPayload,
): Promise<ApiRow | null> {
  return http
    .patch<ApiRow>(`/v1/admin/access/menus/${encodeURIComponent(menuKey)}`, payload)
    .then((res) => unwrap<ApiRow>(res))
}

/** 删除菜单定义。 */
export function deleteAccessMenu(menuKey: string): Promise<ApiRow | null> {
  return http
    .delete<ApiRow>(`/v1/admin/access/menus/${encodeURIComponent(menuKey)}`)
    .then((res) => unwrap<ApiRow>(res))
}

/**
 * 审批人列表（按范围配置）。
 * 行字段通常为 ID / SCOPE_TYPE / SCOPE_ID / USERNAME / REMARK / CREATED_AT。
 */
export function fetchAccessApprovers(): Promise<ApiRow[]> {
  return http.get('/v1/admin/access/approvers').then((res) => unwrap<ApiRow[]>(res) ?? [])
}

/**
 * 新增审批人。
 */
export function createAccessApprover(payload: AccessApproverPayload): Promise<ApiRow | null> {
  return http
    .post<ApiRow>('/v1/admin/access/approvers', payload)
    .then((res) => unwrap<ApiRow>(res))
}

/** 删除审批人。 */
export function deleteAccessApprover(id: string | number): Promise<ApiRow | null> {
  return http
    .delete<ApiRow>(`/v1/admin/access/approvers/${encodeURIComponent(id)}`)
    .then((res) => unwrap<ApiRow>(res))
}

/**
 * 菜单授权列表。
 * 行字段为 ID / SUBJECT_TYPE / SUBJECT_ID / MENU_KEY / CAP / SOURCE /
 * STATUS / REASON / EXPIRY_AT / CREATED_AT / UPDATED_AT。
 */
export function fetchAccessGrants(): Promise<ApiRow[]> {
  return http.get('/v1/admin/access/grants').then((res) => unwrap<ApiRow[]>(res) ?? [])
}

/**
 * 新增授权。
 */
export function createAccessGrant(payload: AccessGrantPayload): Promise<ApiRow | null> {
  return http.post<ApiRow>('/v1/admin/access/grants', payload).then((res) => unwrap<ApiRow>(res))
}

/**
 * 批量授权。
 * @returns data.count 为实际授权的条目数。
 */
export function batchCreateAccessGrants(
  payload: BatchAccessGrantPayload,
): Promise<{ count: number } | null> {
  return http
    .post<{ count: number }>('/v1/admin/access/grants/batch', payload)
    .then((res) => unwrap<{ count: number }>(res))
}

/** 撤销指定授权。 */
export function revokeAccessGrant(id: string | number): Promise<ApiRow | null> {
  return http.post<ApiRow>(`/v1/admin/access/grants/${id}/revoke`).then((res) => unwrap<ApiRow>(res))
}

/**
 * 待审批的权限申请（后端只返回 PENDING）。
 * 行字段为 ID / USERNAME / SERVER_ID / MENU_KEY / REQUEST_TYPE / REASON / STATUS /
 * APPROVER / APPROVE_NOTE / GRANT_ID / CREATED_AT / DECIDED_AT。
 * APPROVER_SCOPE（camelCase approverScope）：PRIMARY=业务审批，FALLBACK=IT 兜底，
 * 可能为空（归为“其他”）。
 * REQUEST_TYPE：GRANT=申请授权，REVOKE=申请取消个人授权。
 */
export function fetchAccessRequests(): Promise<ApiRow[]> {
  return http.get('/v1/admin/access/requests').then((res) => unwrap<ApiRow[]>(res) ?? [])
}

/** 批准申请，note 为可选的审批备注。 */
export function approveAccessRequest(id: string | number, note?: string): Promise<ApiRow | null> {
  return http
    .post<ApiRow>(`/v1/admin/access/requests/${id}/approve`, note ? { note } : {})
    .then((res) => unwrap<ApiRow>(res))
}

/** 拒绝申请，note 为可选的审批备注。 */
export function rejectAccessRequest(id: string | number, note?: string): Promise<ApiRow | null> {
  return http
    .post<ApiRow>(`/v1/admin/access/requests/${id}/reject`, note ? { note } : {})
    .then((res) => unwrap<ApiRow>(res))
}
