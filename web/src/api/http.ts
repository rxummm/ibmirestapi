import axios, { type AxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'
import { i18n } from '../i18n'
import { reportError } from '../utils/errorReporter'

declare module 'axios' {
  // 自定义配置：silent 表示调用方自行处理错误，拦截器不弹全局提示。
  // eslint-disable-next-line @typescript-eslint/no-unused-vars -- 泛型 D 必须与 axios 原声明保持一致（P3 保留的唯一 any）
  export interface AxiosRequestConfig<D = any> {
    silent?: boolean
  }
}

/**
 * Axios 实例的对外类型。
 *
 * 响应拦截器默认返回 `response.data`（blob 下载除外），与 Axios 原生
 * `Promise<AxiosResponse<T>>` 不同，因此这里用泛型门面描述真实返回结构。
 */
export interface HttpClient {
  get<T = unknown>(url: string, config?: AxiosRequestConfig): Promise<T>
  delete<T = unknown>(url: string, config?: AxiosRequestConfig): Promise<T>
  post<T = unknown>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T>
  put<T = unknown>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T>
  patch<T = unknown>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T>
}

export interface ConfigureHttpOptions {
  tokenProvider?: () => string
  unauthorizedHandler?: () => void
}

/** API 层通用的 Axios 配置（含取消信号与 silent）。 */
export type HttpConfig = AxiosRequestConfig

/**
 * 全局 Axios 实例。
 *
 * token 的读取与 401 后的清理/跳转由 main.ts 通过 configureHttp 注入，
 * 这样 http.ts 不直接依赖 Pinia store 或 router，避免循环引用。
 */
const instance = axios.create({
  baseURL: '/api',
  timeout: 15000,
})

let tokenProvider = () => ''
let unauthorizedHandler = () => {}

export function configureHttp({
  tokenProvider: getToken,
  unauthorizedHandler: onUnauthorized,
}: ConfigureHttpOptions = {}): void {
  if (getToken) tokenProvider = getToken
  if (onUnauthorized) unauthorizedHandler = onUnauthorized
}

instance.interceptors.request.use((config) => {
  const token = tokenProvider()
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

instance.interceptors.response.use(
  // 默认直接返回响应体；blob 下载（如审计 CSV）需要保留 headers 与原始数据
  (response) => (response.config?.responseType === 'blob' ? response : response.data),
  (error) => {
    // 主动取消（AbortController）不是错误，静默交给调用方处理。
    if (error.code === 'ERR_CANCELED' || error.name === 'CanceledError') {
      return Promise.reject(error)
    }

    const status = error.response?.status
    const message =
      error.response?.data?.message || error.message || i18n.global.t('common.networkError')

    if (status === 401) {
      unauthorizedHandler()
    }

    // 只上报服务端错误（5xx）、网络错误与未知错误；
    // 4xx（含 401/403/404/429）是预期内的业务响应，交给页面 / 全局提示处理。
    if (status === undefined || status >= 500) {
      reportError(error, {
        source: 'axios',
        status,
        request: { method: error.config?.method, url: error.config?.url },
      })
    }

    // silent：调用方自行处理错误（如偏好同步失败时静默回退到 localStorage）。
    if (!error.config?.silent) {
      ElMessage.error(message)
    }
    return Promise.reject(error)
  },
)

const http = instance as unknown as HttpClient

export default http
