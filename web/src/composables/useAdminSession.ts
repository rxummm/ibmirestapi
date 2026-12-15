import { computed, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import { refreshAdminSession } from '../api/auth'
import { useAuthStore } from '../stores/auth'
import { useTagsStore } from '../stores/tags'
import { useInterval } from './useInterval'
import { broadcastSessionMessage } from './useCrossTabSession'

/** 读取秒级环境变量，缺失或非法时使用默认值。 */
function envSeconds(raw: string | undefined, fallback: number): number {
  const value = Number(raw)
  return Number.isFinite(value) && value > 0 ? value : fallback
}

/** 剩余时间不足该阈值时自动续期（默认 10 分钟）。 */
const RENEW_THRESHOLD_MS = envSeconds(import.meta.env.VITE_SESSION_RENEW_SECONDS, 600) * 1000
/** 倒计时进入警告态的阈值（默认 2 分钟）。 */
const WARN_THRESHOLD_MS = envSeconds(import.meta.env.VITE_SESSION_WARN_SECONDS, 120) * 1000

/**
 * 管理台会话监控：倒计时、临近过期自动续期、到期提示并退出。
 *
 * 只在 TokenCountdown 中挂载一次；状态是组件级 ref，不跨实例共享。
 */
export function useAdminSession() {
  const { t } = useI18n()
  const auth = useAuthStore()
  const tagsStore = useTagsStore()
  const router = useRouter()

  const now = ref<number>(Date.now())
  /** 续期请求进行中，避免每秒重复请求。 */
  let renewing = false
  /** 记录续期失败的 expiresAt，避免过期前反复重试。 */
  let renewFailedFor = 0
  /** 到期提示是否已经弹出，避免重复处理。 */
  let expiring = false
  /** 已为哪个 expiresAt 发过浏览器通知，避免每秒重复提醒。 */
  let notifiedFor = 0

  const remainingMs = computed<number>(() => Math.max(0, auth.expiresAt - now.value))
  const remainingText = computed<string>(() => {
    const totalSeconds = Math.floor(remainingMs.value / 1000)
    const minutes = String(Math.floor(totalSeconds / 60)).padStart(2, '0')
    const seconds = String(totalSeconds % 60).padStart(2, '0')
    return `${minutes}:${seconds}`
  })
  const isWarning = computed<boolean>(() => remainingMs.value <= WARN_THRESHOLD_MS)

  /** 清理会话并回到登录页。 */
  function goToLogin(): void {
    stop()
    broadcastSessionMessage({ type: 'logout' })
    auth.clear()
    tagsStore.clear()
    router.replace({ name: 'login' })
  }

  /** 到期：提示后清理会话并跳转登录页。 */
  async function expire(): Promise<void> {
    if (expiring) return
    expiring = true
    stop()
    // 关掉可能还开着的提示框，避免两个弹窗叠在一起。
    ElMessageBox.close()
    try {
      await ElMessageBox.alert(t('header.sessionExpired'), t('header.sessionExpiredTitle'), {
        confirmButtonText: t('header.relogin'),
        type: 'warning',
      })
    } catch {
      // 关闭提示也视为确认，继续清理会话。
    } finally {
      goToLogin()
    }
  }

  /**
   * 页面隐藏且用户已授权时，用浏览器通知提醒会话即将到期。
   * 未授权时什么都不做（不主动弹权限框，避免打断操作）。
   */
  function notifyExpiring(expiresAt: number): void {
    if (notifiedFor === expiresAt) return
    if (typeof document === 'undefined' || !document.hidden) return
    if (typeof Notification === 'undefined' || Notification.permission !== 'granted') return
    notifiedFor = expiresAt
    try {
      new Notification(t('header.sessionExpiringTitle'), {
        body: t('header.sessionExpiring'),
        tag: 'ibmirestapi-session-expiring',
      })
    } catch {
      // 部分环境（移动端 / 无通知能力）不支持直接构造 Notification。
    }
  }

  /** 临近过期：自动续期并更新 token / expiresAt。 */
  async function renew(): Promise<void> {
    if (renewing || expiring) return
    const expiresAt = auth.expiresAt
    if (!expiresAt || renewFailedFor === expiresAt) return

    renewing = true
    const sessionToken = auth.token
    try {
      const result = await refreshAdminSession()
      // 请求期间已到期/退出/重新登录：丢弃旧会话的续期结果。
      if (expiring || auth.token !== sessionToken) return
      const previousExpiresAt = auth.expiresAt
      auth.refreshSession(result)
      // 同步给其它标签页，避免它们按旧时间误判过期。
      broadcastSessionMessage({
        type: 'renewed',
        expiresAt: auth.expiresAt || undefined,
        expiresIn: Number(result?.expiresIn) || undefined,
      })
      // 没有实际延长有效期也视为失败，避免每秒重复请求。
      renewFailedFor = auth.expiresAt > previousExpiresAt ? 0 : expiresAt
    } catch {
      // 错误提示由 Axios 拦截器统一展示；等 token 自然过期后再提示。
      renewFailedFor = expiresAt
    } finally {
      renewing = false
    }
  }

  function tick(): void {
    now.value = Date.now()
    const expiresAt = auth.expiresAt
    if (!expiresAt) return

    if (now.value >= expiresAt) {
      void expire()
      return
    }

    if (expiresAt - now.value <= WARN_THRESHOLD_MS) {
      notifyExpiring(expiresAt)
    }

    if (expiresAt - now.value <= RENEW_THRESHOLD_MS) {
      void renew()
    }
  }

  const { start, stop } = useInterval(tick, 1000)

  onMounted(start)

  return { remainingText, isWarning }
}
