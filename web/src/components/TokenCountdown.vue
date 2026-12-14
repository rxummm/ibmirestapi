<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'
import { useAuthStore } from '../stores/auth'

const { t } = useI18n()
const auth = useAuthStore()
const router = useRouter()

const now = ref(Date.now())
let timer = null

const remainingMs = computed(() => Math.max(0, auth.expiresAt - now.value))
const remainingText = computed(() => {
  const totalSeconds = Math.floor(remainingMs.value / 1000)
  const minutes = String(Math.floor(totalSeconds / 60)).padStart(2, '0')
  const seconds = String(totalSeconds % 60).padStart(2, '0')
  return `${minutes}:${seconds}`
})
const isWarning = computed(() => remainingMs.value <= 60_000)

function tick() {
  now.value = Date.now()
  if (auth.expiresAt && now.value >= auth.expiresAt) {
    stop()
    auth.clear()
    router.replace({ name: 'login' })
  }
}

function stop() {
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
    :title="t('header.tokenRemaining')"
  >
    {{ t('header.tokenLeft', { time: remainingText }) }}
  </el-tag>
</template>
