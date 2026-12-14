/**
 * localStorage 键统一登记处。
 * 所有键都带项目前缀，避免同一浏览器下多个管理台互相覆盖。
 */
export const STORAGE_KEYS = {
  locale: 'ibmirestapi-locale',
  collapsed: 'ibmirestapi-collapsed',
  theme: 'ibmirestapi-theme',
  themeColor: 'ibmirestapi-theme-color',
  visitedViews: 'ibmirestapi-visited-views',
  adminSession: 'ibmirestapi-admin-session',
}
