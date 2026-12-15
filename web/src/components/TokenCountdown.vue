<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '../stores/auth'
import { useTagsStore } from '../stores/tags'

const { t } = useI18n()
const auth = useAuthStore()
const tagsStore = useTagsStore()
const router = useRouter()

const now = ref<number>(Date.now())
let timer: ReturnType<typeof setInterval> | null = null

const remainingMs = computed<number>(() => Math.max(0, auth.expiresAt - now.value))
const remainingText = computed<string>(() => {
  const totalSeconds = Math.floor(remainingMs.value / 1000)
  const minutes = String(Math.floor(totalSeconds / 60)).padStart(2, '0')
  const seconds = String(totalSeconds % 60).padStart(2, '0')
  return `${minutes}:${seconds}`
})
const isWarning = computed<boolean>(() => remainingMs.value <= 60_000)

/** 会话到期：清理认证与标签页，回到登录页并提示。 */
function expire(): void {
  stop()
  auth.clear()
  tagsStore.clear()
  ElMessage.warning(t('header.sessionExpired'))
  router.replace({ name: 'login' })
}

function tick(): void {
  now.value = Date.now()
  if (auth.expiresAt && now.value >= auth.expiresAt) {
    expire()
  }
}

function stop(): void {
  if (timer) {
    clearInterval(timer)
    timer = null
  }
}

onMounted(() => {
  timer = setInterval(tick, 1000)
})

onBeforeUnmount(stop)
</script>

<template>
  <el-tag
    :type="isWarning ? 'danger' : 'success'"
    effect="plain"
    class="token-countdown"
    :title="t('header.tokenRemaining')"
  >
    {{ t('header.tokenLeft', { time: remainingText }) }}
  </el-tag>
</template>

<style scoped>
.token-countdown {
  flex-shrink: 0;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

/* 小屏幕空间有限：隐藏倒计时，但组件仍挂着，到期自动登出逻辑不受影响。 */
@media (max-width: 768px) {
  .token-countdown {
    display: none;
  }
}
</style>
