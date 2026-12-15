<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import { RefreshLeft, Search } from '@element-plus/icons-vue'

/**
 * 查询栏容器：关键字输入框 + 查询 / 重置按钮。
 *
 * - 默认插槽：额外筛选控件（下拉、日期、第二个输入框等）
 * - #right 插槽：右侧内容（导出、刷新等操作）
 */
interface Props {
  /** 关键字，支持 v-model */
  modelValue?: string | number
  /** 关键字输入框占位符，同时作为 aria-label */
  placeholder?: string
}

withDefaults(defineProps<Props>(), {
  modelValue: '',
  placeholder: '',
})

const emit = defineEmits<{
  'update:modelValue': [value: string]
  search: []
  reset: []
}>()

const { t } = useI18n()
</script>

<template>
  <div class="search-bar query-bar">
    <el-input
      :model-value="modelValue"
      :placeholder="placeholder"
      :aria-label="placeholder"
      clearable
      @update:model-value="emit('update:modelValue', $event)"
      @keyup.enter="emit('search')"
    />

    <slot />

    <el-button type="primary" :icon="Search" @click="emit('search')">
      {{ t('common.search') }}
    </el-button>
    <el-button :icon="RefreshLeft" @click="emit('reset')">
      {{ t('common.reset') }}
    </el-button>

    <div v-if="$slots.right" class="query-bar__right">
      <slot name="right" />
    </div>
  </div>
</template>

<style scoped>
.query-bar__right {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-2);
  margin-left: auto;
}
</style>
