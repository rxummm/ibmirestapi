<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'

/**
 * 时间文本：按当前界面语言格式化 ISO / 日期字符串。
 * 空值显示 '-'，无法解析的值原样返回，避免页面出现 Invalid Date。
 */
interface Props {
  /** ISO 字符串、日期字符串、毫秒/秒时间戳 */
  value?: string | number | Date | null
}

const props = withDefaults(defineProps<Props>(), {
  value: '',
})

const { locale } = useI18n()

function toDate(raw: string | number | Date): Date {
  if (raw instanceof Date) return raw

  // 纯数字按时间戳处理：小于 1e12 视为秒级（JWT / Instant 常见）
  if (typeof raw === 'number' || /^\d+$/.test(String(raw))) {
    let ms = Number(raw)
    if (ms < 1e12) ms *= 1000
    return new Date(ms)
  }
  return new Date(raw)
}

const text = computed<string>(() => {
  const raw = props.value
  if (raw === null || raw === undefined || raw === '') return '-'

  const date = toDate(raw)
  if (Number.isNaN(date.getTime())) return String(raw)

  return new Intl.DateTimeFormat(locale.value, {
    dateStyle: 'medium',
    timeStyle: 'medium',
  }).format(date)
})
</script>

<template>
  <span class="time-text">{{ text }}</span>
</template>

<style scoped>
.time-text {
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}
</style>
