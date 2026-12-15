<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { usePreferences } from '../composables/usePreferences'

/**
 * 行密度切换（全局偏好，会同步到后端用户偏好）。
 * 独立成组件，方便放在表格头部或页面工具栏里。
 */
const { t } = useI18n()
const { tableDensity, setTableDensity } = usePreferences()
const isCompact = computed<boolean>(() => tableDensity.value === 'compact')

function setDensity(value: string): void {
  setTableDensity(value === 'compact' ? 'compact' : 'default')
}
</script>

<template>
  <div class="density-toggle" role="group" :aria-label="t('table.density')">
    <button
      type="button"
      class="density-toggle__btn"
      :class="{ 'is-active': !isCompact }"
      :aria-pressed="!isCompact"
      @click="setDensity('default')"
    >
      {{ t('table.densityDefault') }}
    </button>
    <button
      type="button"
      class="density-toggle__btn"
      :class="{ 'is-active': isCompact }"
      :aria-pressed="isCompact"
      @click="setDensity('compact')"
    >
      {{ t('table.densityCompact') }}
    </button>
  </div>
</template>

<style scoped>
.density-toggle {
  display: inline-flex;
  height: 32px;
  overflow: hidden;
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius-sm);
}

.density-toggle__btn {
  display: inline-flex;
  align-items: center;
  padding: 0 10px;
  border: 0;
  background: var(--app-card-bg);
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
  line-height: 18px;
  cursor: pointer;
  transition: background var(--app-transition-fast), color var(--app-transition-fast);
}

.density-toggle__btn + .density-toggle__btn {
  border-left: 1px solid var(--app-border);
}

.density-toggle__btn:hover {
  color: var(--app-primary);
}

.density-toggle__btn.is-active {
  background: var(--app-primary-soft);
  color: var(--app-primary);
  font-weight: 600;
}
</style>
