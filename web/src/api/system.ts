import http from './http'
import { unwrap } from './unwrap'
import type { ApiRow } from '../types/api'

/** 管理端系统运行时信息（Bearer，需 ibmi.admin）。 */
export function fetchSystemInfo(): Promise<ApiRow | null> {
  return http.get('/v1/admin/system').then((res) => unwrap<ApiRow>(res) ?? null)
}
