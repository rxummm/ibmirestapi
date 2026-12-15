<script setup lang="ts">
import { onErrorCaptured, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Refresh } from '@element-plus/icons-vue'
import { reportError } from '../utils/errorReporter'

/**
 * 全局错误边界：捕获子树中渲染 / 生命周期抛出的异常，
 * 展示友好错误页并提供重新加载，避免整页白屏。
 */
const { t } = useI18n()
const error = ref<Error | null>(null)

onErrorCaptured((err) => {
  error.value = err as Error
  reportError(err, { source: 'error-boundary' })
  // 阻止错误继续向上冒泡，交给本组件展示。
  return false
})

function reload(): void {
  window.location.reload()
}
</script>

<template>
  <div v-if="error" class="error-boundary" role="alert">
    <el-result
      icon="error"
      :title="t('errorBoundary.title')"
      :sub-title="t('errorBoundary.subtitle')"
    >
      <template #extra>
        <el-button type="primary" :icon="Refresh" @click="reload">
          {{ t('common.reload') }}
        </el-button>
      </template>
    </el-result>
  </div>
  <slot v-else />
</template>

<style scoped>
.error-boundary {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  min-height: 60vh;
  padding: 24px;
}
</style>
