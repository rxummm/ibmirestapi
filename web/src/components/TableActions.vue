<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import type { TableActionItem } from '../types/ui'

/**
 * 表格操作列：把 [{ key, labelKey, type, icon, handler, hidden }] 渲染成
 * 统一间距的文字按钮，危险操作用 type="danger"。
 */
interface Props {
  /** 操作项列表 */
  actions?: TableActionItem[]
}

withDefaults(defineProps<Props>(), {
  actions: () => [],
})

const { t, te } = useI18n()

/** labelKey 已存在时翻译，否则按原文显示，方便局部复用 */
function labelOf(action: TableActionItem): string {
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
        :aria-label="action.ariaLabel"
        :loading="action.loading"
        :disabled="action.disabled"
        @click="action.handler?.()"
      >
        {{ labelOf(action) }}
      </el-button>
    </template>
  </div>
</template>
