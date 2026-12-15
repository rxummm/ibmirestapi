import { getCurrentInstance, onActivated, onDeactivated, onUnmounted, ref, type Ref } from 'vue'

export interface UseTimeoutReturn {
  /** 是否正在等待回调执行 */
  isActive: Ref<boolean>
  /** 开始计时；已在计时则先取消再重新计时（可临时覆盖延迟） */
  start: (delay?: number) => void
  /** 取消计时 */
  stop: () => void
  /** 重新计时，start 的别名，便于在防抖场景表达意图 */
  restart: (delay?: number) => void
}

/**
 * 可手动控制的 setTimeout：
 * - 组件卸载（onUnmounted）与 keep-alive 失活（onDeactivated）时自动清理；
 * - 失活前正在计时的话，重新激活（onActivated）后恢复计时；
 * - 在组件外调用（如模块级单例）也能工作，只是不注册生命周期钩子。
 */
export function useTimeout(callback: () => void, delay: number): UseTimeoutReturn {
  let timer: ReturnType<typeof setTimeout> | null = null
  let currentDelay = delay
  let activeBeforeDeactivate = false
  const isActive = ref<boolean>(false)

  function stop(): void {
    if (timer !== null) {
      clearTimeout(timer)
      timer = null
    }
    isActive.value = false
  }

  function start(nextDelay?: number): void {
    if (nextDelay !== undefined) currentDelay = nextDelay
    stop()
    timer = setTimeout(() => {
      timer = null
      isActive.value = false
      callback()
    }, currentDelay)
    isActive.value = true
  }

  function restart(nextDelay?: number): void {
    start(nextDelay)
  }

  if (getCurrentInstance()) {
    onUnmounted(stop)
    onDeactivated(() => {
      activeBeforeDeactivate = isActive.value
      stop()
    })
    onActivated(() => {
      if (activeBeforeDeactivate) start()
      activeBeforeDeactivate = false
    })
  }

  return { isActive, start, stop, restart }
}
