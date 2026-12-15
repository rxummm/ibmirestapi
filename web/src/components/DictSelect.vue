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
  modelValue?: string | number
  /** 字典名或选项数组 */
  dict?: string | DictOption[]
  placeholder?: string
  clearable?: boolean
  filterable?: boolean
}

const props = withDefaults(defineProps<Props>(), {
  modelValue: '',
  dict: '',
  placeholder: '',
  clearable: true,
  filterable: false,
})

const emit = defineEmits<{
  'update:modelValue': [value: string | number]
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
    style="width: 100%"
    @update:model-value="emit('update:modelValue', $event)"
  >
    <el-option
      v-for="option in options"
      :key="option.value"
      :label="labelOf(option)"
      :value="option.value"
    />
  </el-select>
</template>
