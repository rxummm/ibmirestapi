import { getCurrentInstance, onBeforeUnmount } from 'vue'

/** 抖动动画的 class 名与时长，与 common.css 中的 @keyframes app-shake 对应。 */
export const FORM_SHAKE_CLASS = 'app-shake'
export const FORM_SHAKE_DURATION = 300

/** 系统是否开启「减少动态效果」。 */
export function prefersReducedMotion(): boolean {
  return (
    typeof window !== 'undefined' &&
    typeof window.matchMedia === 'function' &&
    window.matchMedia('(prefers-reduced-motion: reduce)').matches
  )
}

export interface FormFeedback {
  /** 给元素加 300ms 抖动 class；减少动效或目标不是元素时直接跳过。 */
  shake: (target: unknown) => void
}

/**
 * 表单校验失败反馈：抖动元素 300ms。
 * 连续失败时会重新播放；组件卸载时清理定时器与 class。
 */
export function useFormFeedback(): FormFeedback {
  const timers = new Map<HTMLElement, number>()

  function shake(target: unknown): void {
    if (typeof HTMLElement === 'undefined' || !(target instanceof HTMLElement)) return
    if (prefersReducedMotion()) return

    const el = target
    const existing = timers.get(el)
    if (existing !== undefined) clearTimeout(existing)

    // 先移除再加回，连续校验失败时动画也能从头播放。
    el.classList.remove(FORM_SHAKE_CLASS)
    void el.offsetWidth
    el.classList.add(FORM_SHAKE_CLASS)

    timers.set(
      el,
      setTimeout(() => {
        el.classList.remove(FORM_SHAKE_CLASS)
        timers.delete(el)
      }, FORM_SHAKE_DURATION),
    )
  }

  function cleanup(): void {
    for (const [el, timer] of timers) {
      clearTimeout(timer)
      el.classList.remove(FORM_SHAKE_CLASS)
    }
    timers.clear()
  }

  // 允许在组件之外（例如单元测试）直接调用。
  if (getCurrentInstance()) onBeforeUnmount(cleanup)

  return { shake }
}
