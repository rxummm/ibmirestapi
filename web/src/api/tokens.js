import http from './http'

/**
 * 以指定客户端身份签发临时 token（Bearer，需 ibmi.admin）。
 * 返回 OAuth 标准字段（access_token / token_type / expires_in / scope），
 * 不包 code/data 信封，因此这里不做 unwrap。
 * @param {{ clientId: string, scope?: string }} payload
 */
export function issueToken(payload) {
  return http.post('/v1/admin/token-tool', payload)
}
