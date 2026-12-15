<script setup lang="ts">
import { useI18n } from 'vue-i18n'

/**
 * 统一错误态：错误提示 + 可选的重试按钮。
 * 页面只需要传文案，并通过 retry 事件触发重新加载。
 */
interface Props {
  /** 错误标题；留空时使用 common.networkError */
  title?: string
  /** 补充说明（可选） */
  description?: string
  /** 是否显示重试按钮 */
  showRetry?: boolean
  /** 重试按钮文案；留空时使用 common.reload */
  retryText?: string
}

withDefaults(defineProps<Props>(), {
  title: '',
  description: '',
  showRetry: true,
  retryText: '',
})

const emit = defineEmits<{
  retry: []
}>()

const { t } = useI18n()
</script>

<template>
  <el-alert
    :title="title || t('common.networkError')"
    type="error"
    show-icon
    :closable="false"
  >
    <div class="error-state">
      <p v-if="description" class="error-state__desc">{{ description }}</p>
      <el-button v-if="showRetry" link type="primary" @click="emit('retry')">
        {{ retryText || t('common.reload') }}
      </el-button>
    </div>
  </el-alert>
</template>

<style scoped>
.error-state {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.error-state__desc {
  margin: 0;
  line-height: 1.5;
}
</style>
