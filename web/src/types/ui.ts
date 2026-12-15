/**
 * 前端 UI 组件的公共类型。
 *
 * 放在 types/ 下，供 DataTable / StatusTag 等组件与页面共同引用，
 * 避免每个页面各写一份结构相同的本地 interface。
 */
import type { Component } from 'vue'
import type { ButtonProps } from 'element-plus'

/** DataTable 列定义（与 components/DataTable.vue 的 props 保持一致）。 */
export interface TableColumn {
  key: string
  label?: string
  width?: number | string
  minWidth?: number | string
  align?: 'left' | 'center' | 'right'
  showOverflowTooltip?: boolean
  fixed?: boolean | 'left' | 'right'
}

/** el-tag 支持的标签类型。 */
export type TagType = 'primary' | 'success' | 'warning' | 'info' | 'danger'

/** StatusTag 映射项：完整配置，或直接给标签类型字符串。 */
export interface StatusTagEntry {
  labelKey?: string
  label?: string
  type?: TagType
}

/** StatusTag 的 map prop。 */
export type StatusTagMap = Record<string, StatusTagEntry | string>

/** 图标组件（MENU_ICONS 的值）。 */
export type IconComponent = Component

/** TableActions 的单个操作项。 */
export interface TableActionItem {
  key: string
  labelKey?: string
  label?: string
  /** 屏幕阅读器用的完整名称；行内操作应带上行上下文。 */
  ariaLabel?: string
  type?: ButtonProps['type']
  icon?: IconComponent
  handler?: () => void
  hidden?: boolean
  loading?: boolean
  disabled?: boolean
}
