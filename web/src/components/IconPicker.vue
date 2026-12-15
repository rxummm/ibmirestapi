<script setup lang="ts">
import { computed, ref, type Component } from 'vue'
import { useI18n } from 'vue-i18n'
import * as ElementPlusIcons from '@element-plus/icons-vue'

/**
 * 图标选择器：v-model 绑定图标名（如 'Tickets'），
 * 弹层内提供搜索与 @element-plus/icons-vue 图标网格。
 */
interface Props {
  modelValue?: string
  disabled?: boolean
}

const props = withDefaults(defineProps<Props>(), {
  modelValue: '',
  disabled: false,
})

const emit = defineEmits<{
  'update:modelValue': [value: string]
}>()
const { t } = useI18n()

const visible = ref<boolean>(false)
const keyword = ref<string>('')

/** 图标库全量列表，名称即后端存储的字符串 */
const allIcons = Object.entries(ElementPlusIcons).map(([name, component]) => ({
  name,
  component,
}))

const filteredIcons = computed(() => {
  const text = keyword.value.trim().toLowerCase()
  if (!text) return allIcons
  return allIcons.filter((icon) => icon.name.toLowerCase().includes(text))
})

const currentIcon = computed<Component | undefined>(
  () => (ElementPlusIcons as Record<string, Component>)[props.modelValue],
)

function select(name: string): void {
  emit('update:modelValue', name)
  visible.value = false
  keyword.value = ''
}

function clear(): void {
  emit('update:modelValue', '')
  visible.value = false
  keyword.value = ''
}
</script>

<template>
  <el-popover
    v-model:visible="visible"
    placement="bottom-start"
    :width="340"
    trigger="click"
    :disabled="disabled"
  >
    <template #reference>
      <el-button class="icon-picker__trigger" :disabled="disabled">
        <el-icon v-if="currentIcon" class="icon-picker__current">
          <component :is="currentIcon" />
        </el-icon>
        <span :class="{ 'icon-picker__placeholder': !modelValue }">
          {{ modelValue || t('iconPicker.placeholder') }}
        </span>
      </el-button>
    </template>

    <div class="icon-picker">
      <el-input
        v-model="keyword"
        :placeholder="t('iconPicker.search')"
        :aria-label="t('iconPicker.search')"
        clearable
        size="small"
      />

      <div v-if="filteredIcons.length" class="icon-picker__grid">
        <button
          v-for="icon in filteredIcons"
          :key="icon.name"
          type="button"
          class="icon-picker__item"
          :class="{ 'icon-picker__item--active': icon.name === modelValue }"
          :title="icon.name"
          :aria-label="icon.name"
          @click="select(icon.name)"
        >
          <el-icon :size="18">
            <component :is="icon.component" />
          </el-icon>
        </button>
      </div>
      <el-empty v-else :image-size="48" :description="t('iconPicker.empty')" />

      <div v-if="modelValue" class="icon-picker__footer">
        <el-button link type="danger" @click="clear">
          {{ t('iconPicker.clear') }}
        </el-button>
      </div>
    </div>
  </el-popover>
</template>

<style scoped>
.icon-picker__trigger {
  width: 100%;
  justify-content: flex-start;
  gap: var(--app-space-2);
}

.icon-picker__current {
  color: var(--app-primary);
}

.icon-picker__placeholder {
  color: var(--app-text-muted);
}

.icon-picker {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-2);
}

.icon-picker__grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(34px, 1fr));
  gap: var(--app-space-1);
  max-height: 260px;
  padding: 2px;
  overflow: auto;
}

.icon-picker__item {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  padding: 0;
  border: 1px solid transparent;
  border-radius: var(--app-radius-sm);
  background: transparent;
  color: var(--app-text-regular);
  cursor: pointer;
  transition:
    background var(--app-transition-fast),
    border-color var(--app-transition-fast),
    color var(--app-transition-fast);
}

.icon-picker__item:hover {
  background: var(--app-hover-bg);
  color: var(--app-primary);
}

.icon-picker__item:focus-visible {
  outline: 2px solid var(--app-primary);
  outline-offset: 1px;
}

.icon-picker__item--active {
  border-color: var(--app-primary);
  background: var(--app-primary-soft);
  color: var(--app-primary);
}

.icon-picker__footer {
  display: flex;
  justify-content: flex-end;
  border-top: 1px solid var(--app-border-light);
  padding-top: var(--app-space-1);
}
</style>
