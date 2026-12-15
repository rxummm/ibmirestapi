import http from './http'
import { unwrap } from './unwrap'
import { fetchServers } from './servers'

const segment = (value) => encodeURIComponent(String(value ?? ''))
const get = (url, config) => http.get(url, config).then((res) => unwrap(res))

/** 当前 token 可访问的服务器列表（数据浏览 / 通用查询 / 模块测试的下拉选项）。 */
export function fetchToolServers(config = {}) {
  return fetchServers(config)
}

/**
 * 指定服务器的库列表（Bearer，需 ibmi.read）。
 * @param {string} serverId
 * @param {{ signal?: AbortSignal }} [config]
 * @returns {Promise<string[]>}
 */
export function fetchLibraries(serverId, config = {}) {
  return get(`/v1/servers/${segment(serverId)}/ibmi/libraries`, config).then((data) =>
    Array.isArray(data) ? data : [],
  )
}

/**
 * 指定库下的表列表（后端已按服务器白名单过滤）。
 * @param {string} serverId
 * @param {string} library
 * @param {{ signal?: AbortSignal }} [config]
 * @returns {Promise<string[]>}
 */
export function fetchTables(serverId, library, config = {}) {
  return get(
    `/v1/servers/${segment(serverId)}/ibmi/${segment(library)}/tables`,
    config,
  ).then((data) => (Array.isArray(data) ? data : []))
}

/**
 * 分页查询表数据，返回 { columns, rows, page, size, totalElements }，
 * 其中 rows 是二维数组（每行按 columns 顺序排列）。
 * @param {string} serverId
 * @param {string} library
 * @param {string} table
 * @param {{ page?: number, size?: number }} [params]
 * @param {{ signal?: AbortSignal }} [config]
 */
export function fetchTableData(serverId, library, table, params = {}, config = {}) {
  return get(
    `/v1/servers/${segment(serverId)}/${segment(library)}/${segment(table)}`,
    { ...config, params },
  )
}

/**
 * 订单模块（需服务器声明 orders 能力）。
 * 返回 { content, page, size, totalElements }。
 */
export function fetchOrders(serverId, params = {}, config = {}) {
  return get(`/v1/servers/${segment(serverId)}/orders`, { ...config, params })
}

/**
 * 客户模块（需服务器声明 customers 能力）。
 * 返回 { content, page, size, totalElements }。
 */
export function fetchCustomers(serverId, params = {}, config = {}) {
  return get(`/v1/servers/${segment(serverId)}/customers`, { ...config, params })
}
