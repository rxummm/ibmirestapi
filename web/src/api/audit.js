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
 * @param {{ signal?: AbortSignal }} [config] 额外的 Axios 配置（如取消信号）
 */
export function fetchAuditLogs(params = {}, config = {}) {
  const query = compactParams(params)

  return http.get('/v1/admin/audit', { ...config, params: query }).then(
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
 * 按 traceId 查询同一次请求链路的全部审计事件（Bearer，需 ibmi.admin）。
 * 后端可能返回数组或分页对象，调用方负责归一化。
 * @param {string} traceId
 * @param {{ signal?: AbortSignal }} [config] 额外的 Axios 配置（如取消信号）
 */
export function fetchAuditTrace(traceId, config = {}) {
  return http
    .get(`/v1/admin/audit/trace/${encodeURIComponent(traceId)}`, config)
    .then((res) => unwrap(res) ?? [])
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
