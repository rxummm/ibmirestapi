<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { DICTS, type DictOption } from '../constants/dict'

/**
 * 字典下拉框：选项来自 constants/dict.ts，文案统一走 i18n。
 *
 * dict 既可以是 DICTS 中的字典名（如 'ORDER_STATUS'），
 * 也可以直接传入 [{ value, labelKey }] 选项数组，方便局部字典复用。
 */
interface Props {
  modelValue?: string
  /** 字典名或选项数组 */
  dict?: string | DictOption[]
  placeholder?: string
  clearable?: boolean
  filterable?: boolean
  disabled?: boolean
}

const props = withDefaults(defineProps<Props>(), {
  modelValue: '',
  dict: '',
  placeholder: '',
  clearable: true,
  filterable: false,
  disabled: false,
})

const emit = defineEmits<{
  'update:modelValue': [value: string]
}>()
const { t } = useI18n()

const options = computed<DictOption[]>(() => {
  if (Array.isArray(props.dict)) return props.dict
  return DICTS[props.dict] || []
})

function labelOf(option: DictOption & { label?: string }): string {
  if (option.labelKey) return t(option.labelKey)
  return option.label ?? String(option.value)
}
</script>

<template>
  <el-select
    :model-value="modelValue"
    :placeholder="placeholder"
    :clearable="clearable"
    :filterable="filterable"
    :disabled="disabled"
    class="dict-select"
    @update:model-value="emit('update:modelValue', String($event ?? ''))"
  >
    <el-option
      v-for="option in options"
      :key="option.value"
      :label="labelOf(option)"
      :value="option.value"
    />
  </el-select>
</template>

<style scoped>
.dict-select {
  width: 100%;
}
</style>
