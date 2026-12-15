<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { DICTS } from '../constants/dict'

/**
 * 字典下拉框：选项来自 constants/dict.js，文案统一走 i18n。
 *
 * dict 既可以是 DICTS 中的字典名（如 'ORDER_STATUS'），
 * 也可以直接传入 [{ value, labelKey }] 选项数组，方便局部字典复用。
 */
const props = defineProps({
  modelValue: { type: [String, Number], default: '' },
  /** 字典名或选项数组 */
  dict: { type: [String, Array], default: '' },
  placeholder: { type: String, default: '' },
  clearable: { type: Boolean, default: true },
  filterable: { type: Boolean, default: false },
})

const emit = defineEmits(['update:modelValue'])
const { t } = useI18n()

const options = computed(() => {
  if (Array.isArray(props.dict)) return props.dict
  return DICTS[props.dict] || []
})

function labelOf(option) {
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
