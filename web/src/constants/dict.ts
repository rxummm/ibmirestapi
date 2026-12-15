import type { TagType } from '../types/ui'

/**
 * 前端字典：业务枚举值 → i18n labelKey + Element Plus 语义类型。
 *
 * - value：后端返回的枚举值
 * - labelKey：语言包中的文案 key，展示时统一走 t(labelKey)
 * - type：与 el-tag 的 type 对齐（primary / success / info / warning / danger），
 *   供 StatusTag 直接复用
 *
 * 新增字典时保持 value 与后端枚举一致，不要在这里写死展示文案。
 */
export interface DictOption {
  value: string
  labelKey: string
  type?: TagType
}

export const DICTS: Record<string, DictOption[]> = {
  ORDER_STATUS: [
    { value: 'OPEN', labelKey: 'orders.statusValue.OPEN', type: 'primary' },
    { value: 'PROCESSING', labelKey: 'orders.statusValue.PROCESSING', type: 'warning' },
    { value: 'COMPLETED', labelKey: 'orders.statusValue.COMPLETED', type: 'success' },
    { value: 'CANCELLED', labelKey: 'orders.statusValue.CANCELLED', type: 'info' },
  ],
  // 模块测试页的订单状态：文案与颜色集中在这里，页面只按 value 查表。
  MODULE_ORDER_STATUS: [
    { value: 'OPEN', labelKey: 'tools.modules.status.OPEN', type: 'success' },
    { value: 'SHIPPED', labelKey: 'tools.modules.status.SHIPPED', type: 'warning' },
    { value: 'CLOSED', labelKey: 'tools.modules.status.CLOSED', type: 'info' },
  ],
  // 权限管理：主体类型与权限级别（筛选与表单共用）。
  ACCESS_SUBJECT_TYPE: [
    { value: 'USER', labelKey: 'access.subjectType.USER' },
    { value: 'GROUP', labelKey: 'access.subjectType.GROUP' },
    { value: 'EVERYONE', labelKey: 'access.subjectType.EVERYONE' },
  ],
  ACCESS_CAP: [
    { value: 'USE', labelKey: 'access.cap.USE', type: 'success' },
    { value: 'VIEW', labelKey: 'access.cap.VIEW', type: 'warning' },
    { value: 'NONE', labelKey: 'access.cap.NONE', type: 'info' },
  ],
}

/** HTTP 方法 → el-tag 语义类型（审计日志、接口测试等复用）。 */
export const HTTP_METHOD_TYPES: Record<string, TagType> = {
  GET: 'success',
  POST: 'primary',
  PUT: 'warning',
  PATCH: 'warning',
  DELETE: 'danger',
}

/** 按方法名取标签类型；未知方法回退 info。 */
export function httpMethodType(method: unknown): TagType {
  return HTTP_METHOD_TYPES[String(method || '').toUpperCase()] || 'info'
}

/** HTTP 状态码 → 标签类型：5xx 危险、4xx 警告、其余成功，非数字回退 info。 */
export function httpStatusType(status: unknown): TagType {
  const code = Number(status)
  if (!Number.isFinite(code)) return 'info'
  if (code >= 500) return 'danger'
  if (code >= 400) return 'warning'
  return 'success'
}

/**
 * 按名称取字典选项；名称不存在时返回空数组，方便模板直接遍历。
 */
export function dictOptions(name?: string): DictOption[] {
  return name ? DICTS[name] || [] : []
}
