import http from './http'
import { unwrap } from './unwrap'

/** 管理端系统运行时信息（Bearer，需 ibmi.admin）。 */
export function fetchSystemInfo() {
  return http.get('/v1/admin/system').then((res) => unwrap(res) ?? null)
}
