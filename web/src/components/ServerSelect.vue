<script setup>
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'

const props = defineProps({
  modelValue: { type: String, default: '' },
  /** [{ serverId, description? }] */
  options: { type: Array, default: () => [] },
  loading: { type: Boolean, default: false },
  disabled: { type: Boolean, default: false },
  placeholder: { type: String, default: '' },
  emptyText: { type: String, default: '' },
})

const emit = defineEmits(['update:modelValue'])
const { t } = useI18n()

const resolvedPlaceholder = computed(() => props.placeholder || t('server.selectPlaceholder'))
const resolvedEmptyText = computed(() => props.emptyText || t('server.empty'))
</script>

<template>
  <el-select
    :model-value="modelValue"
    :loading="loading"
    :disabled="disabled"
    :placeholder="resolvedPlaceholder"
    :no-data-text="resolvedEmptyText"
    filterable
    style="width: 100%"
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
