<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'

/**
 * 状态标签：把后端枚举值渲染成统一风格的 el-tag。
 *
 * map 支持两种写法：
 * - { OPEN: { labelKey: 'orders.statusValue.OPEN', type: 'primary' } }
 * - { OPEN: 'primary' }（标签直接显示原始 value）
 *
 * 未在 map 中声明的值原样显示，避免新增枚举时页面空白。
 */
const props = defineProps({
  /** 后端返回的枚举值 */
  value: { type: [String, Number, Boolean], default: '' },
  /** 枚举值 → 文案 key / 标签类型 */
  map: { type: Object, default: () => ({}) },
})

const { t } = useI18n()

/** 统一成 { labelKey?, label?, type } 结构，兼容 map 的两种写法 */
const entry = computed(() => {
  const item = props.map?.[props.value]
  if (typeof item === 'string') return { type: item }
  if (item && typeof item === 'object') return item
  return null
})

const tagType = computed(() => entry.value?.type || 'info')

const label = computed(() => {
  const empty = props.value === null || props.value === undefined || props.value === ''
  if (empty) return '-'

  const item = entry.value
  if (!item) return String(props.value)
  if (item.labelKey) return t(item.labelKey)
  if (item.label !== undefined) return item.label
  return String(props.value)
})
</script>

<template>
  <el-tag :type="tagType" size="small" effect="plain">{{ label }}</el-tag>
</template>
