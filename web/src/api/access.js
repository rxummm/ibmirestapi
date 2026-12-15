import http from './http'
import { unwrap } from './unwrap'

/**
 * 管理端菜单树（Bearer，需 ibmi.admin）。
 * 管理视图包含 level=0 的隐藏节点，节点字段为
 * { menuKey, titleKey, path, icon, level, children }。
 */
export function fetchAccessMenus() {
  return http.get('/v1/admin/access/menus').then((res) => unwrap(res) ?? [])
}

/**
 * 新增菜单定义。
 * @param {{ menuKey: string, parentKey?: string|null, titleKey: string,
 *           path?: string|null, icon?: string|null, sortNo?: number,
 *           zone?: 'PUBLIC'|'WORK'|'OPS'|string|null }} payload
 *        zone 默认 WORK；父子菜单必须同 ZONE，OPS 仅保留给运维菜单。
 */
export function createAccessMenu(payload) {
  return http.post('/v1/admin/access/menus', payload).then((res) => unwrap(res))
}

/**
 * 修改菜单定义（按 menuKey 定位）。
 * @param {string} menuKey
 * @param {{ parentKey?: string|null, titleKey?: string, path?: string|null,
 *           icon?: string|null, sortNo?: number,
 *           zone?: 'PUBLIC'|'WORK'|'OPS'|string|null }} payload
 */
export function updateAccessMenu(menuKey, payload) {
  return http
    .patch(`/v1/admin/access/menus/${encodeURIComponent(menuKey)}`, payload)
    .then((res) => unwrap(res))
}

/** 删除菜单定义。 */
export function deleteAccessMenu(menuKey) {
  return http
    .delete(`/v1/admin/access/menus/${encodeURIComponent(menuKey)}`)
    .then((res) => unwrap(res))
}

/**
 * 审批人列表（按范围配置）。
 * 行字段通常为 ID / SCOPE_TYPE / SCOPE_ID / USERNAME / REMARK / CREATED_AT。
 */
export function fetchAccessApprovers() {
  return http.get('/v1/admin/access/approvers').then((res) => unwrap(res) ?? [])
}

/**
 * 新增审批人。
 * @param {{ scopeType: 'ALL'|'ZONE'|'GROUP', scopeId?: string,
 *           username: string, remark?: string }} payload
 */
export function createAccessApprover(payload) {
  return http.post('/v1/admin/access/approvers', payload).then((res) => unwrap(res))
}

/** 删除审批人。 */
export function deleteAccessApprover(id) {
  return http
    .delete(`/v1/admin/access/approvers/${encodeURIComponent(id)}`)
    .then((res) => unwrap(res))
}

/**
 * 菜单授权列表。
 * 行字段为 ID / SUBJECT_TYPE / SUBJECT_ID / MENU_KEY / CAP / SOURCE /
 * STATUS / REASON / EXPIRY_AT / CREATED_AT / UPDATED_AT。
 */
export function fetchAccessGrants() {
  return http.get('/v1/admin/access/grants').then((res) => unwrap(res) ?? [])
}

/**
 * 新增授权。
 * @param {{ subjectType: 'USER'|'GROUP'|'EVERYONE', subjectId: string,
 *           menuKey: string, cap: 'USE'|'VIEW'|'NONE', reason: string,
 *           expiryAt?: string }} payload
 */
export function createAccessGrant(payload) {
  return http.post('/v1/admin/access/grants', payload).then((res) => unwrap(res))
}

/**
 * 批量授权。
 * @param {{ subjectType: 'USER'|'GROUP'|'EVERYONE', subjectIds: string[],
 *           menuKeys: string[], cap: 'USE'|'VIEW'|'NONE', reason: string,
 *           expiryAt?: string }} payload
 * @returns {Promise<{ count: number } | null>} data.count 为实际授权的条目数。
 */
export function batchCreateAccessGrants(payload) {
  return http.post('/v1/admin/access/grants/batch', payload).then((res) => unwrap(res))
}

/** 撤销指定授权。 */
export function revokeAccessGrant(id) {
  return http.post(`/v1/admin/access/grants/${id}/revoke`).then((res) => unwrap(res))
}

/**
 * 待审批的权限申请（后端只返回 PENDING）。
 * 行字段为 ID / USERNAME / SERVER_ID / MENU_KEY / REQUEST_TYPE / REASON / STATUS /
 * APPROVER / APPROVE_NOTE / GRANT_ID / CREATED_AT / DECIDED_AT。
 * APPROVER_SCOPE（camelCase approverScope）：PRIMARY=业务审批，FALLBACK=IT 兜底，
 * 可能为空（归为“其他”）。
 * REQUEST_TYPE：GRANT=申请授权，REVOKE=申请取消个人授权。
 */
export function fetchAccessRequests() {
  return http.get('/v1/admin/access/requests').then((res) => unwrap(res) ?? [])
}

/** 批准申请，note 为可选的审批备注。 */
export function approveAccessRequest(id, note) {
  return http
    .post(`/v1/admin/access/requests/${id}/approve`, note ? { note } : {})
    .then((res) => unwrap(res))
}

/** 拒绝申请，note 为可选的审批备注。 */
export function rejectAccessRequest(id, note) {
  return http
    .post(`/v1/admin/access/requests/${id}/reject`, note ? { note } : {})
    .then((res) => unwrap(res))
}
