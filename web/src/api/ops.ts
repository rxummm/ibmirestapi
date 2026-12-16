import http, { type HttpConfig } from './http'
import { unwrap } from './unwrap'
import type { PageData } from '../types/api'
import { compactParams, normalizePage, pageParams } from '../utils/ops'

/**
 * IBM i 运维监控（ops）API：只读，全部是 GET，
 * 前缀 /api/v1/servers/{serverId}/ops（需 ops 能力与 ibmi.admin scope）。
 *
 * 行类型按 OpsService 里的 SELECT 列名定义（IBM i 返回大写列名），
 * 字段全部可选：不同 IBM i 版本可能缺少个别列。
 */

/** 后端动态行：列为大写字段名，值为原样返回。 */
export type OpsRow = Record<string, unknown>

/** 作业列表行（QSYS2.ACTIVE_JOB_INFO）。 */
export type JobRow = OpsRow & {
  JOB_NUMBER?: string
  USER_NAME?: string
  JOB_NAME?: string
  JOB_TYPE?: string
  JOB_STATUS?: string
  SUBSYSTEM?: string
  CPU_TIME?: number
  WAIT_TIME?: number
  ELAPSED_TIME?: number
}

/** 作业详情行：在列表字段基础上增加当前用户、功能、输出队列等。 */
export type JobDetailRow = JobRow & {
  CURRENT_USER?: string
  FUNCTION_TYPE?: string
  FUNCTION_USAGE?: string
  OUTPUT_QUEUE_LIBRARY_NAME?: string
  OUTPUT_QUEUE_NAME?: string
  THREAD_COUNT?: number
  MEMORY_POOL?: number
  ENTRY_TIMESTAMP?: string
}

/** 作业日志行（QSYS2.JOBLOG_INFO）。 */
export type JobLogRow = OpsRow & {
  SEQUENCE?: number
  MESSAGE_ID?: string
  MESSAGE_TYPE?: string
  SEVERITY?: number
  MESSAGE_TEXT?: string
  MESSAGE_TIMESTAMP?: string
}

/** 消息队列行（QSYS2.MESSAGE_QUEUE_INFO）。 */
export type MessageQueueRow = OpsRow & {
  MESSAGE_QUEUE_NAME?: string
  MESSAGE_QUEUE_LIBRARY?: string
  MESSAGE_QUEUE_TYPE?: string
  MESSAGE_COUNT?: number
}

/** 消息行（QSYS2.MESSAGE_QUEUE_MESSAGE_INFO）。 */
export type MessageRow = OpsRow & {
  MESSAGE_QUEUE_NAME?: string
  MESSAGE_QUEUE_LIBRARY?: string
  MESSAGE_ID?: string
  MESSAGE_TYPE?: string
  SEVERITY?: number
  MESSAGE_TEXT?: string
  FROM_USER?: string
  MESSAGE_TIMESTAMP?: string
}

/** 系统状态行（QSYS2.SYSTEM_STATUS_INFO）。 */
export type SystemStatusRow = OpsRow & {
  CURRENT_SYSTEM_NAME?: string
  OS_VERSION?: string
  CONFIGURED_CPUS?: number
  CPU_UTILIZATION_PERCENT?: number
  TOTAL_JOBS_IN_SYSTEM?: number
  ACTIVE_JOBS_IN_SYSTEM?: number
  SYSTEM_ASP_USED?: number
}

/** 内存池行（QSYS2.MEMORY_POOL_INFO）。 */
export type MemoryPoolRow = OpsRow & {
  POOL_ID?: number
  POOL_NAME?: string
  CURRENT_SIZE?: number
  DEFINED_SIZE?: number
  RESERVED_SIZE?: number
  CURRENT_THREADS?: number
  MAXIMUM_ACTIVE_THREADS?: number
}

/** 性能接口返回：系统状态 + 内存池列表。 */
export interface PerformanceData {
  system: SystemStatusRow
  memoryPools: MemoryPoolRow[]
}

/** ASP 行（QSYS2.ASP_INFO）。 */
export type AspRow = OpsRow & {
  ASP_NUMBER?: number
  ASP_NAME?: string
  ASP_STATE?: string
  TOTAL_CAPACITY?: number
  TOTAL_USED?: number
  DISK_UNITS?: number
  MIRRORED?: boolean | string | number
}

/** 临时存储行（QSYS2.SYSTMPSTG）。 */
export type TempStorageRow = OpsRow & {
  JOB_NAME?: string
  JOB_USER?: string
  JOB_NUMBER?: string
  CURRENT_TEMPORARY_STORAGE?: number
  PEAK_TEMPORARY_STORAGE?: number
}

/** 用户档案行（QSYS2.USER_INFO）。 */
export type UserRow = OpsRow & {
  AUTHORIZATION_NAME?: string
  STATUS?: string
  USER_CLASS_NAME?: string
  TEXT_DESCRIPTION?: string
  PREVIOUS_SIGNON?: string
  SPECIAL_AUTHORITIES?: string
  GROUP_PROFILE_NAME?: string
  SUPPLEMENTAL_GROUP_LIST?: string
  DAYS_UNTIL_PASSWORD_EXPIRES?: number
}

/** 子系统行（QSYS2.SUBSYSTEM_INFO）。 */
export type SubsystemRow = OpsRow & {
  SUBSYSTEM_NAME?: string
  SUBSYSTEM_LIBRARY_NAME?: string
  SUBSYSTEM_STATUS?: string
  ACTIVE_JOBS?: number
  MAXIMUM_ACTIVE_JOBS?: number
  POOL_ID?: number
}

/** 作业队列行（QSYS2.JOB_QUEUE_INFO）。 */
export type JobQueueRow = OpsRow & {
  JOB_QUEUE_NAME?: string
  JOB_QUEUE_LIBRARY?: string
  JOB_QUEUE_STATUS?: string
  NUMBER_OF_JOBS?: number
  MAXIMUM_ACTIVE_JOBS?: number
  SUBSYSTEM_NAME?: string
}

/** 作业列表筛选条件。 */
export interface JobQuery {
  jobUser?: string
  status?: string
  page?: number
  size?: number
}

/** 消息列表筛选条件。 */
export interface MessageQuery {
  queue?: string
  severity?: number | null
  page?: number
  size?: number
}

/** 作业的唯一标识：后端按 jobNumber/jobUser/jobName 定位。 */
export interface JobKey {
  jobNumber: string
  jobUser: string
  jobName: string
}

const segment = (value: unknown): string => encodeURIComponent(String(value ?? ''))

function opsBase(serverId: string): string {
  return `/v1/servers/${segment(serverId)}/ops`
}

function jobUrl(serverId: string, job: JobKey): string {
  return `${opsBase(serverId)}/jobs/${segment(job.jobNumber)}/${segment(job.jobUser)}/${segment(job.jobName)}`
}

function get<T>(url: string, config: HttpConfig = {}): Promise<T> {
  return http.get<T>(url, config).then((res) => unwrap<T>(res))
}

function arrayOf<T>(payload: unknown): T[] {
  return Array.isArray(payload) ? (payload as T[]) : []
}

/** 作业列表（分页）。 */
export function fetchJobs(
  serverId: string,
  query: JobQuery = {},
  config: HttpConfig = {},
): Promise<PageData<JobRow>> {
  const { page, size } = pageParams(query.page, query.size)
  return get<unknown>(`${opsBase(serverId)}/jobs`, {
    ...config,
    params: compactParams({
      jobUser: query.jobUser?.trim(),
      status: query.status,
      page,
      size,
    }),
  }).then((data) => normalizePage<JobRow>(data, size))
}

/** 作业详情。 */
export function fetchJob(
  serverId: string,
  job: JobKey,
  config: HttpConfig = {},
): Promise<JobDetailRow> {
  return get<JobDetailRow>(jobUrl(serverId, job), config).then((data) => data ?? {})
}

/** 作业日志（分页，默认每页 50 条）。 */
export function fetchJobLog(
  serverId: string,
  job: JobKey,
  query: Pick<JobQuery, 'page' | 'size'> = {},
  config: HttpConfig = {},
): Promise<PageData<JobLogRow>> {
  const { page, size } = pageParams(query.page, query.size ?? 50)
  return get<unknown>(`${jobUrl(serverId, job)}/log`, {
    ...config,
    params: { page, size },
  }).then((data) => normalizePage<JobLogRow>(data, size))
}

/** 消息队列列表。 */
export function fetchMessageQueues(
  serverId: string,
  config: HttpConfig = {},
): Promise<MessageQueueRow[]> {
  return get<unknown>(`${opsBase(serverId)}/message-queues`, config).then((data) =>
    arrayOf<MessageQueueRow>(data),
  )
}

/** 消息列表（分页，可按队列名与最低严重级别筛选）。 */
export function fetchMessages(
  serverId: string,
  query: MessageQuery = {},
  config: HttpConfig = {},
): Promise<PageData<MessageRow>> {
  const { page, size } = pageParams(query.page, query.size)
  return get<unknown>(`${opsBase(serverId)}/messages`, {
    ...config,
    params: compactParams({
      queue: query.queue,
      severity: query.severity,
      page,
      size,
    }),
  }).then((data) => normalizePage<MessageRow>(data, size))
}

/** 性能信息：系统状态 + 内存池。 */
export function fetchPerformance(
  serverId: string,
  config: HttpConfig = {},
): Promise<PerformanceData> {
  return get<Partial<PerformanceData>>(`${opsBase(serverId)}/performance`, config).then((data) => ({
    system: data?.system ?? {},
    memoryPools: Array.isArray(data?.memoryPools) ? data.memoryPools : [],
  }))
}

/** ASP 存储信息。 */
export function fetchAspInfo(serverId: string, config: HttpConfig = {}): Promise<AspRow[]> {
  return get<unknown>(`${opsBase(serverId)}/storage/asp`, config).then((data) =>
    arrayOf<AspRow>(data),
  )
}

/** 临时存储占用。 */
export function fetchTempStorage(
  serverId: string,
  config: HttpConfig = {},
): Promise<TempStorageRow[]> {
  return get<unknown>(`${opsBase(serverId)}/storage/temp-storage`, config).then((data) =>
    arrayOf<TempStorageRow>(data),
  )
}

/** 用户档案列表。 */
export function fetchUsers(serverId: string, config: HttpConfig = {}): Promise<UserRow[]> {
  return get<unknown>(`${opsBase(serverId)}/users`, config).then((data) => arrayOf<UserRow>(data))
}

/** 子系统列表。 */
export function fetchSubsystems(
  serverId: string,
  config: HttpConfig = {},
): Promise<SubsystemRow[]> {
  return get<unknown>(`${opsBase(serverId)}/subsystems`, config).then((data) =>
    arrayOf<SubsystemRow>(data),
  )
}

/** 作业队列列表。 */
export function fetchJobQueues(serverId: string, config: HttpConfig = {}): Promise<JobQueueRow[]> {
  return get<unknown>(`${opsBase(serverId)}/job-queues`, config).then((data) =>
    arrayOf<JobQueueRow>(data),
  )
}
