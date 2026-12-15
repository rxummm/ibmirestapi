import { useI18n } from 'vue-i18n'
import type { StatusTagMap, TagType } from '../types/ui'

/** 授权主体类型（对话框 / 筛选共用）。 */
export const SUBJECT_TYPES: string[] = ['USER', 'GROUP', 'EVERYONE']
/** 权限级别。 */
export const CAPS: string[] = ['USE', 'VIEW', 'NONE']
/** 差异视图支持的主体类型。 */
export const DIFF_SUBJECT_TYPES: string[] = ['USER', 'GROUP']

/** CAP 列统一走 StatusTag，文案与颜色与原标签一致。 */
export const capStatusMap: StatusTagMap = {
  USE: { labelKey: 'access.cap.USE', type: 'success' },
  VIEW: { labelKey: 'access.cap.VIEW', type: 'warning' },
  NONE: { labelKey: 'access.cap.NONE', type: 'info' },
}

/** 授权状态列。 */
export const grantStatusMap: StatusTagMap = {
  ACTIVE: { labelKey: 'access.status.ACTIVE', type: 'success' },
  REVOKED: { labelKey: 'access.status.REVOKED', type: 'info' },
  EXPIRED: { labelKey: 'access.status.EXPIRED', type: 'warning' },
}

/** days 为 null 表示永久（清空 expiryAt）。 */
export function setExpiry(target: { expiryAt: Date | null }, days: number | null): void {
  target.expiryAt = days === null ? null : new Date(Date.now() + days * 24 * 60 * 60 * 1000)
}

/** 菜单级别 → 标签颜色。 */
export function levelType(level: unknown): TagType {
  const code = Number(level)
  if (code >= 2) return 'success'
  if (code === 1) return 'warning'
  return 'info'
}

/** 主体类型 → 标签颜色。 */
export function subjectTypeTag(type: unknown): TagType {
  switch (String(type || '').toUpperCase()) {
    case 'USER':
      return 'primary'
    case 'GROUP':
      return 'warning'
    case 'EVERYONE':
      return 'info'
    default:
      return 'info'
  }
}

/**
 * 授权相关的翻译辅助：枚举值有对应文案时翻译，否则原样显示。
 */
export function useAccessLabels() {
  const { t, te } = useI18n()

  function translated(prefix: string, value: unknown): string {
    if (value === null || value === undefined || value === '') return '-'
    const key = `${prefix}.${value}`
    return te(key) ? t(key) : String(value)
  }

  function subjectTypeLabel(value: unknown): string {
    return translated('access.subjectType', value)
  }

  function capLabel(value: unknown): string {
    return translated('access.cap', value)
  }

  function levelLabel(level: unknown): string {
    const code = Number(level)
    if (code >= 2) return t('access.level.available')
    if (code === 1) return t('access.level.requiresGrant')
    return t('access.level.hidden')
  }

  return { t, te, translated, subjectTypeLabel, capLabel, levelLabel }
}
