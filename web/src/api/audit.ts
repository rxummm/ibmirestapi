import http, { type HttpConfig } from './http'
import { unwrap } from './unwrap'
import { filenameFromContentDisposition } from '../utils/download'
import type { ApiRow, PageData } from '../types/api'
import type { AxiosResponse } from 'axios'

export interface AuditQuery {
  client?: string
  server?: string
  status?: number | null
  traceId?: string
  page?: number
  size?: number
}

/** 审计导出的结果：CSV 内容与从 Content-Disposition 解析出的文件名。 */
export interface AuditExport {
  blob: Blob
  filename: string
}

/** 去掉空字符串 / null / undefined，避免把它们发给后端。 */
function compactParams(params: AuditQuery): Record<string, unknown> {
  const query: Record<string, unknown> = {}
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
 *
 * 注意：OpenAPI 快照把响应描述为 MapStringObject，实际运行时是分页对象
 * { content, page, size, totalElements }，这里以运行结构为准。
 */
export function fetchAuditLogs(
  params: AuditQuery = {},
  config: HttpConfig = {},
): Promise<PageData<ApiRow>> {
  const query = compactParams(params)

  return http
    .get<PageData<ApiRow>>('/v1/admin/audit', { ...config, params: query })
    .then(
      (res) =>
        unwrap<PageData<ApiRow>>(res) ?? {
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
 */
export function fetchAuditTrace(
  traceId: string,
  config: HttpConfig = {},
): Promise<ApiRow[] | PageData<ApiRow>> {
  return http
    .get<ApiRow[] | PageData<ApiRow>>(
      `/v1/admin/audit/trace/${encodeURIComponent(traceId)}`,
      config,
    )
    .then((res) => unwrap<ApiRow[] | PageData<ApiRow>>(res) ?? [])
}

/**
 * 按当前筛选条件导出审计日志 CSV（Bearer，需 ibmi.admin）。
 * 后端返回 text/csv 附件，文件名取自 Content-Disposition。
 */
export function exportAuditLogs(params: AuditQuery = {}): Promise<AuditExport> {
  return http
    .get<AxiosResponse<Blob>>('/v1/admin/audit/export', {
      params: compactParams(params),
      responseType: 'blob',
    })
    .then((res) => {
      // AxiosHeaders 的联合类型过宽，这里收窄成实际用到的两个成员。
      const headers = res.headers as {
        'content-disposition'?: string
        get?: (name: string) => string | undefined
      }
      return {
        blob: res.data,
        filename: filenameFromContentDisposition(
          headers?.['content-disposition'] ?? headers?.get?.('content-disposition'),
          'audit-export.csv',
        ),
      }
    })
}
