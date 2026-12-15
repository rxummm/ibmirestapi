/**
 * 授权差异计算（纯前端）。
 *
 * 输入是 /admin/access/grants 的行数据，按菜单聚合出：
 * - groupCap：所选用户组的组授权（取最高 CAP）
 * - personalCap：所选用户（含通配菜单 *）的个人授权
 * - finalLevel：尽量对齐后端 effectiveLevels 的规则（个人 NONE 覆盖一切）
 *
 * 后端计算有效级别时使用配置里的用户组关系，前端拿不到该关系，
 * 因此 USER 模式需要调用方传入要参与比较的组 ID（groupIds）。
 */

/** 授权行：后端字段可能是数据库大写列名。 */
export type GrantRow = Record<string, unknown>

export interface AccessDiffInput {
  grants?: GrantRow[]
  subjectType?: string
  subjectId?: string
  groupIds?: string[]
  now?: number
}

export interface AccessDiffRow {
  menuKey: string
  groupCap: number
  personalCap: number
  finalLevel: number
  override: boolean
  extra: boolean
}

const CAP_VALUES: Record<string, number> = { USE: 2, VIEW: 1, NONE: 0 }

/** CAP 文案 → 数值：2=USE，1=VIEW，0=NONE，-1=无授权。 */
export function capValue(cap: unknown): number {
  const key = String(cap ?? '').toUpperCase()
  return Object.prototype.hasOwnProperty.call(CAP_VALUES, key) ? CAP_VALUES[key] : -1
}

/** 数值 → CAP 文案，供 StatusTag 复用现有映射。 */
export function capCode(value: unknown): string {
  const code = Number(value)
  if (code >= 2) return 'USE'
  if (code === 1) return 'VIEW'
  if (code === 0) return 'NONE'
  return ''
}

function isActive(grant: GrantRow, now: number): boolean {
  const status = String(grant?.STATUS || 'ACTIVE').toUpperCase()
  if (status !== 'ACTIVE') return false
  if (!grant?.EXPIRY_AT) return true
  const time = Date.parse(String(grant.EXPIRY_AT))
  return Number.isNaN(time) || time > now
}

function maxCap(grants: GrantRow[]): number {
  let result = -1
  for (const grant of grants) {
    result = Math.max(result, capValue(grant.CAP))
  }
  return result
}

function matchesSubject(grant: GrantRow, subjectType: string, ids: string[]): boolean {
  if (String(grant.SUBJECT_TYPE || '').toUpperCase() !== subjectType) return false
  return ids.includes(String(grant.SUBJECT_ID || '').toUpperCase())
}

function uniqueIds(values: unknown[]): string[] {
  return [...new Set(values.map((value) => String(value).trim().toUpperCase()).filter(Boolean))]
}

export function computeAccessDiff({
  grants = [],
  subjectType = 'USER',
  subjectId = '',
  groupIds = [],
  now = Date.now(),
}: AccessDiffInput = {}): AccessDiffRow[] {
  const subject = String(subjectId || '').trim().toUpperCase()
  if (!subject) return []

  const type = String(subjectType || 'USER').toUpperCase() === 'GROUP' ? 'GROUP' : 'USER'
  const groups = uniqueIds(type === 'GROUP' ? [subject, ...(groupIds || [])] : groupIds || [])
  const active = grants.filter((grant) => isActive(grant, now))

  const groupGrants = active.filter((grant) => matchesSubject(grant, 'GROUP', groups))
  const personalGrants = active.filter((grant) => matchesSubject(grant, 'USER', [subject]))
  const everyoneGrants = active.filter(
    (grant) => String(grant.SUBJECT_TYPE || '').toUpperCase() === 'EVERYONE',
  )

  const menuKeys = new Set<string>()
  for (const grant of [...groupGrants, ...personalGrants]) {
    if (grant.MENU_KEY) menuKeys.add(String(grant.MENU_KEY))
  }
  if (!menuKeys.size) return []

  const byMenu = (list: GrantRow[], menuKey: string): GrantRow[] =>
    list.filter(
      (grant) => String(grant.MENU_KEY || '').toUpperCase() === menuKey.toUpperCase(),
    )

  return [...menuKeys]
    .sort((a, b) => (a === '*' ? 1 : b === '*' ? -1 : a.localeCompare(b)))
    .map((menuKey) => {
      const isWildcardRow = menuKey === '*'
      const personalWildcard = isWildcardRow ? [] : byMenu(personalGrants, '*')
      const personalExact = byMenu(personalGrants, menuKey)
      const personal = [...personalExact, ...personalWildcard]

      const groupCap = maxCap(byMenu(groupGrants, menuKey))
      const personalCap = maxCap(personal)
      const personalNone = personal.some((grant) => capValue(grant.CAP) === 0)

      // 后端还叠加了 EVERYONE 授权（主体 * 或菜单本身），这里只用于最终 level，不单独成列。
      const everyoneCap = maxCap(
        byMenu(everyoneGrants, menuKey).filter((grant) => {
          const id = String(grant.SUBJECT_ID || '').toUpperCase()
          return id === '*' || id === menuKey.toUpperCase()
        }),
      )

      const finalLevel = personalNone
        ? 0
        : Math.max(everyoneCap, groupCap, personalCap, 0)

      return {
        menuKey,
        groupCap,
        personalCap,
        finalLevel,
        override: !isWildcardRow && groupCap > 0 && personalNone,
        extra: !isWildcardRow && !personalNone && personalCap > Math.max(groupCap, 0),
      }
    })
}
