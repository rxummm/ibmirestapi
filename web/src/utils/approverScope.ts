/**
 * 审批范围归一化：PRIMARY（业务审批）/ FALLBACK（IT 兜底）/ OTHER（未标注）。
 *
 * 后端在待审批行上新增 approverScope 字段；这里同时兼容数据库大写列名
 * APPROVER_SCOPE，未知或空值统一归入 OTHER。
 */
export const APPROVER_SCOPES: string[] = ['PRIMARY', 'FALLBACK', 'OTHER']

export function approverScopeCode(value: unknown): string {
  const code = String(value ?? '')
    .trim()
    .toUpperCase()
  return code === 'PRIMARY' || code === 'FALLBACK' ? code : 'OTHER'
}

export function approverScopeOf(row: Record<string, unknown> | null | undefined): string {
  return approverScopeCode(row?.approverScope ?? row?.APPROVER_SCOPE)
}

/** 按范围统计行数，返回 { PRIMARY, FALLBACK, OTHER }。 */
export function summarizeApproverScopes(
  rows: readonly Record<string, unknown>[] | null | undefined,
): Record<string, number> {
  const counts: Record<string, number> = { PRIMARY: 0, FALLBACK: 0, OTHER: 0 }
  for (const row of rows || []) counts[approverScopeOf(row)] += 1
  return counts
}
