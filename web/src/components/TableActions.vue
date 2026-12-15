<script setup>
import { useI18n } from 'vue-i18n'

/**
 * 表格操作列：把 [{ key, labelKey, type, icon, handler, hidden }] 渲染成
 * 统一间距的文字按钮，危险操作用 type="danger"。
 */
defineProps({
  /** 操作项列表 */
  actions: { type: Array, default: () => [] },
})

const { t, te } = useI18n()

/** labelKey 已存在时翻译，否则按原文显示，方便局部复用 */
function labelOf(action) {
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
