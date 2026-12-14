import http from './http'
import { unwrap } from './unwrap'
import { filenameFromContentDisposition } from '../utils/download'

/** 去掉空字符串 / null / undefined，避免把它们发给后端。 */
function compactParams(params) {
  const query = {}
  for (const [key, value] of Object.entries(params)) {
    if (value !== '' && value !== null && value !== undefined) {
      query[key] = value
    }
  }
  return query
}

/**
 * 审计日志分页查询（Bearer，需 ibmi.admin）。
 * 空字符串 / null 参数不会发送给后端。
 * @param {{ client?: string, server?: string, status?: number|null, traceId?: string, page?: number, size?: number }} params
 */
export function fetchAuditLogs(params = {}) {
  const query = compactParams(params)

  return http.get('/v1/admin/audit', { params: query }).then(
    (res) =>
      unwrap(res) ?? {
        content: [],
        page: 0,
        size: query.size ?? 20,
        totalElements: 0,
      },
  )
}

/**
 * 按当前筛选条件导出审计日志 CSV（Bearer，需 ibmi.admin）。
 * 后端返回 text/csv 附件，文件名取自 Content-Disposition。
 * @param {{ client?: string, server?: string, status?: number|null, traceId?: string }} params
 * @returns {Promise<{ blob: Blob, filename: string }>}
 */
export function exportAuditLogs(params = {}) {
  return http
    .get('/v1/admin/audit/export', {
      params: compactParams(params),
      responseType: 'blob',
    })
    .then((res) => ({
      blob: res.data,
      filename: filenameFromContentDisposition(
        res.headers?.['content-disposition'] ?? res.headers?.get?.('content-disposition'),
        'audit-export.csv',
      ),
    }))
}
