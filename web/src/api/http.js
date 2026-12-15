import axios from 'axios'
import { ElMessage } from 'element-plus'
import { i18n } from '../i18n'

/**
 * 全局 Axios 实例。
 *
 * token 的读取与 401 后的清理/跳转由 main.js 通过 configureHttp 注入，
 * 这样 http.js 不直接依赖 Pinia store 或 router，避免循环引用。
 */
const http = axios.create({
  baseURL: '/api',
  timeout: 15000,
})

let tokenProvider = () => ''
let unauthorizedHandler = () => {}

export function configureHttp({ tokenProvider: getToken, unauthorizedHandler: onUnauthorized } = {}) {
  if (getToken) tokenProvider = getToken
  if (onUnauthorized) unauthorizedHandler = onUnauthorized
}

http.interceptors.request.use((config) => {
  const token = tokenProvider()
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

http.interceptors.response.use(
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

    // silent：调用方自行处理错误（如偏好同步失败时静默回退到 localStorage）。
    if (!error.config?.silent) {
      ElMessage.error(message)
    }
    return Promise.reject(error)
  },
)

export default http
