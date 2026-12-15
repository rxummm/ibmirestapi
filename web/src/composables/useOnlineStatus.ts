import { onMounted, onUnmounted, ref, type Ref } from 'vue'

/** “已恢复联网”提示的展示时长。 */
export const ONLINE_RESTORED_NOTICE_MS = 3000

export interface UseOnlineStatusReturn {
  /** 当前是否联网（navigator.onLine）。 */
  online: Ref<boolean>
  /** 刚从离线恢复：用于短暂展示“已恢复”提示。 */
  restored: Ref<boolean>
}

/**
 * 监听浏览器联网状态：
 * - offline 事件后 online 变为 false；
 * - online 事件后 online 变为 true，并让 restored 保持一段时间。
 *
 * 只依赖 navigator.onLine，不做主动探测，避免额外网络请求。
 */
export function useOnlineStatus(): UseOnlineStatusReturn {
  const online = ref<boolean>(
    typeof navigator === 'undefined' || navigator.onLine !== false,
  )
  const restored = ref<boolean>(false)

  let timer: ReturnType<typeof setTimeout> | null = null

  function clearTimer(): void {
    if (timer !== null) {
      clearTimeout(timer)
      timer = null
    }
  }

  function handleOnline(): void {
    if (online.value) return
    online.value = true
    restored.value = true
    clearTimer()
    timer = setTimeout(() => {
      restored.value = false
      timer = null
    }, ONLINE_RESTORED_NOTICE_MS)
  }

  function handleOffline(): void {
    clearTimer()
    restored.value = false
    online.value = false
  }

  onMounted(() => {
    window.addEventListener('online', handleOnline)
    window.addEventListener('offline', handleOffline)
  })

  onUnmounted(() => {
    clearTimer()
    window.removeEventListener('online', handleOnline)
    window.removeEventListener('offline', handleOffline)
  })

  return { online, restored }
}
