<script setup lang="ts">
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'

interface ServerOption {
  serverId: string
  description?: string
}

interface Props {
  modelValue?: string
  /** [{ serverId, description? }] */
  options?: ServerOption[]
  loading?: boolean
  disabled?: boolean
  placeholder?: string
  emptyText?: string
  /** 控件宽度，默认 220px；表单里可传 100%。 */
  width?: string
}

const props = withDefaults(defineProps<Props>(), {
  modelValue: '',
  options: () => [],
  loading: false,
  disabled: false,
  placeholder: '',
  emptyText: '',
  width: '220px',
})

const emit = defineEmits<{
  'update:modelValue': [value: string]
}>()
const { t } = useI18n()

const resolvedPlaceholder = computed<string>(
  () => props.placeholder || t('server.selectPlaceholder'),
)
const resolvedEmptyText = computed<string>(() => props.emptyText || t('server.empty'))

/* 供登录页等场景把焦点放到首个输入框。 */
const selectRef = ref<{ focus: () => void } | null>(null)

function focus(): void {
  selectRef.value?.focus()
}

defineExpose({ focus })
</script>

<template>
  <el-select
    ref="selectRef"
    :model-value="modelValue"
    :loading="loading"
    :disabled="disabled"
    :placeholder="resolvedPlaceholder"
    :no-data-text="resolvedEmptyText"
    filterable
    :style="{ width: props.width }"
    @update:model-value="emit('update:modelValue', $event)"
  >
    <el-option
      v-for="option in options"
      :key="option.serverId"
      :label="option.serverId"
      :value="option.serverId"
    >
      <span>{{ option.serverId }}</span>
      <span v-if="option.description" class="server-option__desc">
        {{ option.description }}
      </span>
    </el-option>
  </el-select>
</template>

<style scoped>
.server-option__desc {
  float: right;
  max-width: 60%;
  overflow: hidden;
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
