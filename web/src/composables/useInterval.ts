import { getCurrentInstance, onActivated, onDeactivated, onUnmounted, ref, type Ref } from 'vue'

export interface UseIntervalReturn {
  /** 定时器是否在运行 */
  isActive: Ref<boolean>
  /** 启动定时器；已在运行则按新间隔重新启动（可临时覆盖间隔） */
  start: (interval?: number) => void
  /** 停止定时器 */
  stop: () => void
  /** 重新启动，start 的别名 */
  restart: (interval?: number) => void
}

/**
 * 可手动控制的 setInterval：
 * - 组件卸载（onUnmounted）与 keep-alive 失活（onDeactivated）时自动清理；
 * - 失活前正在运行的话，重新激活（onActivated）后恢复运行；
 * - 在组件外调用也能工作，只是不注册生命周期钩子。
 */
export function useInterval(callback: () => void, interval: number): UseIntervalReturn {
  let timer: ReturnType<typeof setInterval> | null = null
  let currentInterval = interval
  let activeBeforeDeactivate = false
  const isActive = ref<boolean>(false)

  function stop(): void {
    if (timer !== null) {
      clearInterval(timer)
      timer = null
    }
    isActive.value = false
  }

  function start(nextInterval?: number): void {
    if (nextInterval !== undefined) currentInterval = nextInterval
    stop()
    timer = setInterval(callback, currentInterval)
    isActive.value = true
  }

  function restart(nextInterval?: number): void {
    start(nextInterval)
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
