/**
 * 手写的通用 API 类型。
 *
 * 生成类型在 `api.d.ts`（由 `npm run gen:api` 从 OpenAPI 快照生成，通过
 * tsconfig 的 `@api-generated` 别名引用）。两个文件同名但用途不同：
 * - `api.d.ts`：自动生成，不要手改；
 * - `api.ts`：手写的信封 / 分页 / 管理员信息等通用类型。
 */

export interface ApiEnvelope<T> {
  code: string
  message: string
  data: T
  traceId?: string
}

export interface PageData<T> {
  content: T[]
  page: number
  size: number
  totalElements: number
}

export interface AdminInfo {
  username: string
  serverId: string
  servers: string[]
  scope: string
  permissions?: string[]
  expiresAt?: string
}

/**
 * 后端返回的动态行数据（部分接口是数据库大写列名）。
 * P1 阶段先保持宽松，P3 收紧 strict 时再按接口细化。
 */
export type ApiRow = Record<string, unknown>
