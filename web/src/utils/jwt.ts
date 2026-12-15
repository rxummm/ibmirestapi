/**
 * 解析 JWT payload（仅用于展示 claims）。
 *
 * 安全约定：token 只在调用处短暂存在，解析后立即丢弃，
 * 界面永远不展示完整 token 字符串。
 */
export function decodeJwtPayload(token: unknown): Record<string, unknown> | null {
  if (typeof token !== 'string') return null

  const parts = token.split('.')
  if (parts.length < 2 || !parts[1]) return null

  // base64url -> base64，并补齐 padding
  const base64 = parts[1].replace(/-/g, '+').replace(/_/g, '/')
  const padded = base64.padEnd(Math.ceil(base64.length / 4) * 4, '=')

  try {
    const binary = atob(padded)
    const bytes = Uint8Array.from(binary, (char) => char.charCodeAt(0))
    const json = new TextDecoder('utf-8').decode(bytes)
    const payload: unknown = JSON.parse(json)
    return payload && typeof payload === 'object' ? (payload as Record<string, unknown>) : null
  } catch {
    return null
  }
}
