<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'

interface Props {
  code: string
  icon?: 'success' | 'warning' | 'info' | 'error'
  descriptionKey: string
}

withDefaults(defineProps<Props>(), {
  icon: 'warning',
})

const { t } = useI18n()
const router = useRouter()

function goHome(): void {
  router.push('/')
}

function goBack(): void {
  if (window.history.state?.back) router.back()
  else goHome()
}
</script>

<template>
  <div class="exception-page">
    <el-result :icon="icon" :title="code" :sub-title="t(descriptionKey)">
      <template #extra>
        <el-button plain @click="goBack">{{ t('common.backToPrevious') }}</el-button>
        <el-button type="primary" @click="goHome">{{ t('common.backToConsole') }}</el-button>
      </template>
    </el-result>
  </div>
</template>

<style scoped>
.exception-page {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 100vh;
  padding: 24px;
  background: var(--app-bg);
}
</style>
