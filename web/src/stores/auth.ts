import { defineStore } from 'pinia'
import {
  fetchMe,
  login as loginApi,
  type AdminLoginResponse,
  type AdminRefreshResult,
  type LoginPayload,
} from '../api/auth'
import { STORAGE_KEYS } from '../constants/storageKeys'
import type { AdminInfo } from '../types/api'

interface AuthSession {
  token: string
  tokenType: string
  admin: AdminInfo | null
  expiresAt: number
}

interface AuthState extends AuthSession {
  welcome: { username: string; at: number } | null
}

/**
 * 认证状态。
 *
 * 安全约定：JWT 只保存在 sessionStorage（同一标签页刷新可恢复，关闭标签页即清除），
 * 不写入 localStorage；界面上永远不展示完整 token。
 */
function emptySession(): AuthSession {
  return { token: '', tokenType: 'Bearer', admin: null, expiresAt: 0 }
}

function readSession(): AuthSession {
  try {
    const raw = sessionStorage.getItem(STORAGE_KEYS.adminSession)
    if (!raw) return emptySession()
    const saved = JSON.parse(raw) as Partial<AuthSession> | null
    if (!saved || !saved.token) return emptySession()
    if (saved.expiresAt && Date.now() >= saved.expiresAt) return emptySession()
    return {
      token: saved.token,
      tokenType: saved.tokenType || 'Bearer',
      admin: saved.admin || null,
      expiresAt: saved.expiresAt || 0,
    }
  } catch {
    return emptySession()
  }
}

function writeSession(value: AuthSession): void {
  try {
    if (value && value.token) {
      sessionStorage.setItem(STORAGE_KEYS.adminSession, JSON.stringify(value))
    } else {
      sessionStorage.removeItem(STORAGE_KEYS.adminSession)
    }
  } catch {
    // 存储不可用时退化为仅内存
  }
}

/** 把后端的过期时间（ISO 字符串 / 秒或毫秒时间戳）统一成毫秒。 */
function parseExpiresAt(value: string | number | undefined | null): number {
  if (value === undefined || value === null || value === '') return 0

  if (typeof value === 'number') {
    if (!Number.isFinite(value) || value <= 0) return 0
    // 小于 1e12 视为秒级时间戳，否则按毫秒处理。
    return value < 1e12 ? value * 1000 : value
  }

  const text = String(value).trim()
  const numeric = Number(text)
  if (text !== '' && Number.isFinite(numeric) && numeric > 0) {
    return numeric < 1e12 ? numeric * 1000 : numeric
  }

  const parsed = Date.parse(text)
  return Number.isNaN(parsed) ? 0 : parsed
}

export const useAuthStore = defineStore('auth', {
  state: (): AuthState => ({
    ...readSession(),
    welcome: null,
  }),

  getters: {
    isAuthenticated: (state) => Boolean(state.token),
    username: (state) => state.admin?.username || '',
    scope: (state) => state.admin?.scope || '',
    servers: (state): string[] => state.admin?.servers || [],
  },

  actions: {
    persist() {
      writeSession({
        token: this.token,
        tokenType: this.tokenType,
        admin: this.admin,
        expiresAt: this.expiresAt,
      })
    },

    dismissWelcome() {
      this.welcome = null
    },

    async login({ serverId, username, password }: LoginPayload) {
      const res = await loginApi({ serverId, username, password })
      // 兼容登录接口直接返回或包在 data 中的两种情况
      const payload: Partial<AdminLoginResponse> = res?.accessToken ? res : (res?.data ?? res)

      this.token = payload.accessToken || ''
      this.tokenType = payload.tokenType || 'Bearer'
      this.expiresAt = Date.now() + Number(payload.expiresIn || 0) * 1000
      this.admin = {
        username: payload.username || username,
        serverId: payload.serverId || serverId,
        servers: [payload.serverId || serverId],
        scope: payload.scope || '',
        expiresAt: new Date(this.expiresAt).toISOString(),
      }
      this.persist()

      // 拉取 /me 获取完整的可管理服务器列表与服务器给出的 expiresAt
      await this.loadMe()
      this.welcome = { username: this.admin?.username || username, at: Date.now() }
    },

    async loadMe(): Promise<AdminInfo | null> {
      const me = await fetchMe()
      if (!me) return null

      this.admin = {
        ...(this.admin || {}),
        ...me,
        servers: Array.isArray(me.servers) ? me.servers : this.admin?.servers || [],
      }

      const parsed = me.expiresAt ? Date.parse(me.expiresAt) : NaN
      if (!Number.isNaN(parsed)) {
        this.expiresAt = parsed
      }
      this.persist()
      return me
    },

    clear() {
      this.token = ''
      this.tokenType = 'Bearer'
      this.admin = null
      this.expiresAt = 0
      this.welcome = null
      this.persist()
    },

    /**
     * 会话续期成功后更新 token 与过期时间。
     *
     * 响应里缺少的字段保留原值；expiresAt 优先，其次按 expiresIn 计算。
     */
    refreshSession(result?: AdminRefreshResult | null) {
      if (!result) return

      if (result.accessToken) this.token = result.accessToken
      if (result.tokenType) this.tokenType = result.tokenType

      const expiresAt = parseExpiresAt(result.expiresAt)
      const expiresIn = Number(result.expiresIn)
      if (expiresAt) {
        this.expiresAt = expiresAt
      } else if (Number.isFinite(expiresIn) && expiresIn > 0) {
        this.expiresAt = Date.now() + expiresIn * 1000
      }

      if (this.admin && this.expiresAt) {
        this.admin = { ...this.admin, expiresAt: new Date(this.expiresAt).toISOString() }
      }
      this.persist()
    },
  },
})
