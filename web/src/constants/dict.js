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
export const DICTS = {
  ORDER_STATUS: [
    { value: 'OPEN', labelKey: 'orders.statusValue.OPEN', type: 'primary' },
    { value: 'PROCESSING', labelKey: 'orders.statusValue.PROCESSING', type: 'warning' },
    { value: 'COMPLETED', labelKey: 'orders.statusValue.COMPLETED', type: 'success' },
    { value: 'CANCELLED', labelKey: 'orders.statusValue.CANCELLED', type: 'info' },
  ],
}

/**
 * 按名称取字典选项；名称不存在时返回空数组，方便模板直接遍历。
 * @param {string} name
 * @returns {Array<{ value: string, labelKey: string, type?: string }>}
 */
export function dictOptions(name) {
  return DICTS[name] || []
}
