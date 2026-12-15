/**
 * 菜单 ZONE 归一化。
 *
 * PUBLIC / WORK 为业务可用区域，OPS 保留给运维菜单（不推荐业务菜单使用）。
 * 后端返回 camelCase 的 zone，也兼容数据库大写列名 ZONE。
 */
export const MENU_ZONES: string[] = ['PUBLIC', 'WORK', 'OPS']

export function menuZoneCode(value: unknown): string {
  return String(value ?? '')
    .trim()
    .toUpperCase()
}

export function menuZoneOf(row: Record<string, unknown> | null | undefined): string {
  return menuZoneCode(row?.zone ?? row?.ZONE)
}

export function isKnownMenuZone(value: unknown): boolean {
  return MENU_ZONES.includes(menuZoneCode(value))
}
