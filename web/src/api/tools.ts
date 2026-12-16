import http, { type HttpConfig } from './http'
import { unwrap } from './unwrap'
import { fetchServers } from './servers'
import type { ApiRow, PageData } from '../types/api'

/** 查询参数（page / size / sort 等由具体工具决定）。 */
export type ToolQueryParams = Record<string, unknown>

/** 表数据分页：rows 是二维数组（每行按 columns 顺序排列）。 */
export interface TablePage {
  columns: string[]
  rows: unknown[][]
  page: number
  size: number
  totalElements: number
}

const segment = (value: unknown): string => encodeURIComponent(String(value ?? ''))

function get<T = unknown>(url: string, config?: HttpConfig): Promise<T> {
  return http.get<T>(url, config).then((res) => unwrap<T>(res))
}

/** 当前 token 可访问的服务器列表（数据浏览 / 通用查询 / 模块测试的下拉选项）。 */
export function fetchToolServers(config: HttpConfig = {}): Promise<ApiRow[]> {
  return fetchServers(config)
}

/**
 * 指定服务器的库列表（Bearer，需 ibmi.read）。
 */
export function fetchLibraries(serverId: string, config: HttpConfig = {}): Promise<string[]> {
  return get<string[]>(`/v1/servers/${segment(serverId)}/ibmi/libraries`, config).then((data) =>
    Array.isArray(data) ? data : [],
  )
}

/**
 * 指定库下的表列表（后端已按服务器白名单过滤）。
 */
export function fetchTables(
  serverId: string,
  library: string,
  config: HttpConfig = {},
): Promise<string[]> {
  return get<string[]>(
    `/v1/servers/${segment(serverId)}/ibmi/${segment(library)}/tables`,
    config,
  ).then((data) => (Array.isArray(data) ? data : []))
}

/**
 * 分页查询表数据，返回 { columns, rows, page, size, totalElements }。
 */
export function fetchTableData(
  serverId: string,
  library: string,
  table: string,
  params: ToolQueryParams = {},
  config: HttpConfig = {},
): Promise<TablePage> {
  return get<TablePage>(`/v1/servers/${segment(serverId)}/${segment(library)}/${segment(table)}`, {
    ...config,
    params,
  })
}

/**
 * 订单模块（需服务器声明 orders 能力）。
 * 返回 { content, page, size, totalElements }。
 */
export function fetchOrders(
  serverId: string,
  params: ToolQueryParams = {},
  config: HttpConfig = {},
): Promise<PageData<ApiRow>> {
  return get<PageData<ApiRow>>(`/v1/servers/${segment(serverId)}/orders`, { ...config, params })
}

/**
 * 客户模块（需服务器声明 customers 能力）。
 * 返回 { content, page, size, totalElements }。
 */
export function fetchCustomers(
  serverId: string,
  params: ToolQueryParams = {},
  config: HttpConfig = {},
): Promise<PageData<ApiRow>> {
  return get<PageData<ApiRow>>(`/v1/servers/${segment(serverId)}/customers`, { ...config, params })
}

/**
 * 指定服务器的系统信息（数据库产品、版本、驱动）。
 */
export function fetchServerSystem(serverId: string, config: HttpConfig = {}): Promise<ApiRow | null> {
  return get<ApiRow>(`/v1/servers/${segment(serverId)}/ibmi/system`, config).then((data) => data ?? null)
}
