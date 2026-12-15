import { onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '../stores/auth'
import { useTagsStore } from '../stores/tags'
import { STORAGE_KEYS } from '../constants/storageKeys'

/**
 * 多标签页会话同步。
 *
 * 同一浏览器的多个标签页共享同一个登录态（sessionStorage 按标签隔离，但用户心理上
 * 期望“退出一个标签页，其它标签页也退出”）。这里用 BroadcastChannel 广播会话事件，
 * 不支持时回退到 localStorage 的 storage 事件。
 *
 * - logout：其它标签页清理认证状态并跳转登录页；
 * - renewed：续期成功后同步新的 expiresAt，避免其它标签页误判过期。
 */
export const SESSION_CHANNEL_NAME = 'ibmirestapi-session'

export type CrossTabSessionMessage =
  | { type: 'logout'; at?: number }
  | { type: 'renewed'; expiresAt?: number; expiresIn?: number; at?: number }

/** 创建广播通道；环境不支持（或构造失败）时返回 null，由调用方回退到 storage 事件。 */
function createChannel(): BroadcastChannel | null {
  try {
    return typeof BroadcastChannel === 'function'
      ? new BroadcastChannel(SESSION_CHANNEL_NAME)
      : null
  } catch {
    return null
  }
}

/**
 * 向其它标签页广播一条会话事件。
 *
 * 发送方不需要持有通道：广播是低频操作，临时开关通道比维护单例更简单，
 * 也不会让非组件模块（如 useAdminSession）依赖组件生命周期。
 */
export function broadcastSessionMessage(message: CrossTabSessionMessage): void {
  if (typeof window === 'undefined') return
  const payload = { ...message, at: Date.now() }
  const channel = createChannel()
  if (channel) {
    channel.postMessage(payload)
    channel.close()
    return
  }
  try {
    // storage 事件只在“其它”标签页触发，正好符合广播语义。
    window.localStorage.setItem(STORAGE_KEYS.sessionEvent, JSON.stringify(payload))
  } catch {
    // 隐私模式等场景下存储不可用：静默忽略，不影响本页会话。
  }
}

export interface UseCrossTabSessionReturn {
  /** 主动关闭监听（组件卸载时会自动调用）。 */
  close: () => void
}

/**
 * 在布局组件中挂载会话同步监听；卸载时关闭通道 / 移除事件监听。
 */
export function useCrossTabSession(): UseCrossTabSessionReturn {
  const auth = useAuthStore()
  const tagsStore = useTagsStore()
  const router = useRouter()

  let channel: BroadcastChannel | null = null

  function applyMessage(message: CrossTabSessionMessage | null | undefined): void {
    if (!message || typeof message !== 'object') return
    // 本标签页已经没有会话时无需再处理（例如刚在本页退出）。
    if (!auth.token) return

    if (message.type === 'logout') {
      auth.clear()
      tagsStore.clear()
      if (router.currentRoute.value.name !== 'login') {
        router.replace({ name: 'login' })
      }
      return
    }

    if (message.type === 'renewed') {
      auth.refreshSession({
        expiresAt: message.expiresAt,
        expiresIn: message.expiresIn,
      })
    }
  }

  function handleStorage(event: StorageEvent): void {
    if (event.key !== STORAGE_KEYS.sessionEvent || !event.newValue) return
    try {
      applyMessage(JSON.parse(event.newValue) as CrossTabSessionMessage)
    } catch {
      // 非本模块写入 / 内容损坏：忽略。
    }
  }

  function close(): void {
    channel?.close()
    channel = null
    if (typeof window !== 'undefined') {
      window.removeEventListener('storage', handleStorage)
    }
  }

  onMounted(() => {
    channel = createChannel()
    if (channel) {
      channel.onmessage = (event: MessageEvent<CrossTabSessionMessage>) =>
        applyMessage(event.data)
    } else if (typeof window !== 'undefined') {
      window.addEventListener('storage', handleStorage)
    }
  })

  onUnmounted(close)

  return { close }
}
