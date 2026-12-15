import http from './http'
import type { components } from '@api-generated'

type TokenToolRequest = components['schemas']['TokenToolRequest']
type TokenResponse = components['schemas']['TokenResponse']

/**
 * 以指定客户端身份签发临时 token（Bearer，需 ibmi.admin）。
 * 返回 OAuth 标准字段（access_token / token_type / expires_in / scope），
 * 不包 code/data 信封，因此这里不做 unwrap。
 */
export function issueToken(payload: TokenToolRequest): Promise<TokenResponse> {
  return http.post<TokenResponse>('/v1/admin/token-tool', payload)
}
