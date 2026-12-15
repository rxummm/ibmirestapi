import type { AccessMenuNode } from '../api/access'

type Translate = (key: string) => string
type HasKey = (key: string) => boolean

/** 菜单显示名：优先翻译 titleKey，缺失时回退到 menuKey。 */
export function menuTitle(
  node: AccessMenuNode | null | undefined,
  t: Translate,
  te: HasKey,
): string {
  if (node?.titleKey && te(node.titleKey)) return t(node.titleKey)
  return node?.menuKey || ''
}

/** 把菜单树拍平成节点数组（保持原有顺序）。 */
export function flattenMenus(
  nodes: AccessMenuNode[] | undefined,
  out: AccessMenuNode[] = [],
): AccessMenuNode[] {
  for (const node of nodes || []) {
    if (node?.menuKey) out.push(node)
    if (node?.children?.length) flattenMenus(node.children, out)
  }
  return out
}
