<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'

/**
 * 数字滚动：用 requestAnimationFrame 从当前显示值动画到目标值。
 * 系统开启「减少动态效果」时直接显示最终值。
 */
interface Props {
  /** 目标数值 */
  value: number
  /** 动画时长（毫秒） */
  duration?: number
  /** 小数位数 */
  decimals?: number
}

const props = withDefaults(defineProps<Props>(), {
  duration: 800,
  decimals: 0,
})

const display = ref<number>(0)
let frameId = 0
let runToken = 0

const text = computed<string>(() => {
  const digits = Math.max(0, Math.trunc(props.decimals))
  return display.value.toFixed(digits)
})

function prefersReducedMotion(): boolean {
  return (
    typeof window !== 'undefined' &&
    typeof window.matchMedia === 'function' &&
    window.matchMedia('(prefers-reduced-motion: reduce)').matches
  )
}

function requestFrame(callback: (time: number) => void): number {
  if (typeof window !== 'undefined' && typeof window.requestAnimationFrame === 'function') {
    return window.requestAnimationFrame(callback)
  }
  // 无 rAF 的环境（极旧浏览器 / 部分测试环境）退化为定时器。
  return setTimeout(() => callback(performance.now()), 16)
}

function cancelFrame(id: number): void {
  if (typeof window !== 'undefined' && typeof window.cancelAnimationFrame === 'function') {
    window.cancelAnimationFrame(id)
  } else {
    clearTimeout(id)
  }
}

function stop(): void {
  runToken += 1
  if (frameId) {
    cancelFrame(frameId)
    frameId = 0
  }
}

function animateTo(target: number): void {
  stop()
  const to = Number.isFinite(target) ? target : 0

  if (prefersReducedMotion() || props.duration <= 0) {
    display.value = to
    return
  }

  const from = display.value
  if (from === to) {
    display.value = to
    return
  }

  const token = runToken
  const start = performance.now()

  const step = (now: number): void => {
    if (token !== runToken) return
    const progress = Math.min(1, (now - start) / props.duration)
    // ease-out cubic：起步快、收尾稳。
    const eased = 1 - Math.pow(1 - progress, 3)
    display.value = from + (to - from) * eased
    if (progress < 1) {
      frameId = requestFrame(step)
    } else {
      display.value = to
      frameId = 0
    }
  }

  frameId = requestFrame(step)
}

watch(
  () => props.value,
  (value) => animateTo(value),
  { immediate: true },
)

onBeforeUnmount(stop)
</script>

<template>
  <span class="count-up">{{ text }}</span>
</template>

<style scoped>
.count-up {
  font-variant-numeric: tabular-nums;
}
</style>
