/**
 * 后端内置菜单的 MENU.TITLE_KEY 清单。
 *
 * 来源：api/src/main/java/com/example/ibmirestapi/control/ControlSchemaService.java
 * 的初始菜单与 actions 权限（db/control/V*.sql 中也可能补充）。这些 key 由数据下发，
 * 前端没有静态的 t('...') 调用，因此由 scripts/check-i18n.mjs 读取本文件并校验
 * zh-CN / en-US 两个语言包都存在对应文案。
 *
 * 注意：脚本按字符串字面量解析本文件，新增 key 请保持每行一个单引号字符串。
 */
export const BACKEND_MENU_TITLE_KEYS = [
  'menu.home',
  'menu.data',
  'menu.query',
  'menu.orders',
  'menu.customers',
  'menu.calendar',
  'orders.action.edit',
  'orders.action.delete',
  'orders.action.export',
  'orders.action.import',
  'calendar.action.sync',
  'calendar.action.event',
] as const

export type BackendMenuTitleKey = (typeof BACKEND_MENU_TITLE_KEYS)[number]
