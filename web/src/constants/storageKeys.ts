/**
 * localStorage 键统一登记处。
 * 所有键都带项目前缀，避免同一浏览器下多个管理台互相覆盖。
 */
export const STORAGE_KEYS: Record<string, string> = {
  locale: 'ibmirestapi-locale',
  collapsed: 'ibmirestapi-collapsed',
  theme: 'ibmirestapi-theme',
  themeColor: 'ibmirestapi-theme-color',
  visitedViews: 'ibmirestapi-visited-views',
  adminSession: 'ibmirestapi-admin-session',
  helpContent: 'ibmirestapi-help-content',
  tablePrefs: 'ibmirestapi-table-prefs',
  tableDensity: 'ibmirestapi-table-density',
  savedViews: 'ibmirestapi-saved-views',
  formDraft: 'ibmirestapi-form-draft',
  mfaEnabledHint: 'ibmirestapi-mfa-enabled',
  // 跨标签页会话事件（BroadcastChannel 不可用时的回退通道）
  sessionEvent: 'ibmirestapi-session-event',
}

/** 表格偏好（列宽 / 行密度）的存储键：按页面或表格区分。 */
export function tablePrefKey(table: string, name: string): string {
  return `${STORAGE_KEYS.tablePrefs}:${table}:${name}`
}

/** 保存的筛选视图存储键：按页面区分。 */
export function savedViewsKey(page: string): string {
  return `${STORAGE_KEYS.savedViews}:${page}`
}

/** 表单草稿存储键：scope 形如 `menus:create` 或 `clients:edit:web-console`。 */
export function formDraftKey(scope: string): string {
  return `${STORAGE_KEYS.formDraft}:${scope}`
}

/** MFA 启用状态的本地提示键（后端 /me 未返回状态时的兜底显示）。 */
export function mfaHintKey(username?: string): string {
  return `${STORAGE_KEYS.mfaEnabledHint}:${username || 'anonymous'}`
}
