<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import type { ButtonProps } from 'element-plus'
import type { Component } from 'vue'

/**
 * 表格操作列：把 [{ key, labelKey, type, icon, handler, hidden }] 渲染成
 * 统一间距的文字按钮，危险操作用 type="danger"。
 */
interface ActionItem {
  key: string
  labelKey?: string
  label?: string
  type?: ButtonProps['type']
  icon?: Component
  handler?: () => void
  hidden?: boolean
  loading?: boolean
  disabled?: boolean
}

interface Props {
  /** 操作项列表 */
  actions?: ActionItem[]
}

withDefaults(defineProps<Props>(), {
  actions: () => [],
})

const { t, te } = useI18n()

/** labelKey 已存在时翻译，否则按原文显示，方便局部复用 */
function labelOf(action: ActionItem): string {
  if (!action.labelKey) return action.label || ''
  return te(action.labelKey) ? t(action.labelKey) : action.labelKey
}
</script>

<template>
  <div class="table-actions">
    <template v-for="action in actions" :key="action.key">
      <el-button
        v-if="!action.hidden"
        link
        :type="action.type || 'primary'"
        :icon="action.icon"
        :loading="action.loading"
        :disabled="action.disabled"
        @click="action.handler?.()"
      >
        {{ labelOf(action) }}
      </el-button>
    </template>
  </div>
</template>
