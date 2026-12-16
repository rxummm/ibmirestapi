<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage, type FormInstance } from 'element-plus'
import { Lock, Monitor, User, WarnTriangleFilled } from '@element-plus/icons-vue'
import { useAuthStore } from '../stores/auth'
import { fetchAuthServers } from '../api/auth'
import { setLocale } from '../i18n'
import ServerSelect from '../components/ServerSelect.vue'
import { useFormFeedback } from '../composables/useFormFeedback'

interface ServerOption {
  serverId: string
  description?: string
}

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()
const { t, locale } = useI18n()

const formRef = ref<FormInstance>()
const submitting = ref<boolean>(false)
const servers = ref<ServerOption[]>([])
const serversLoading = ref<boolean>(false)
const serversError = ref<string>('')
const { shake } = useFormFeedback()

const form = reactive({
  serverId: '',
  username: '',
  password: '',
})

/* ---------------- 首个输入框自动聚焦 + Caps Lock 提示 ---------------- */
const serverSelectRef = ref<{ focus: () => void } | null>(null)
const usernameInputRef = ref<{ focus: () => void } | null>(null)
const capsLock = ref<boolean>(false)

/** 聚焦表单首个输入框：服务器未选时是服务器选择，否则是用户名。 */
async function autofocusFirstField(): Promise<void> {
  await nextTick()
  if (form.serverId) usernameInputRef.value?.focus()
  else serverSelectRef.value?.focus()
}

function handlePasswordKey(event: KeyboardEvent): void {
  capsLock.value = Boolean(event.getModifierState?.('CapsLock'))
}

const rules = computed(() => ({
  serverId: [{ required: true, message: t('validation.serverRequired'), trigger: 'change' }],
  username: [{ required: true, message: t('validation.usernameRequired'), trigger: 'blur' }],
  password: [{ required: true, message: t('validation.passwordRequired'), trigger: 'blur' }],
}))

function redirectTarget() {
  const redirect = route.query.redirect
  if (typeof redirect === 'string' && redirect.startsWith('/')) {
    return redirect
  }
  return { name: 'dashboard' }
}

function toggleLocale() {
  setLocale(locale.value === 'en-US' ? 'zh-CN' : 'en-US')
}

async function loadServers() {
  serversLoading.value = true
  serversError.value = ''
  try {
    const list = await fetchAuthServers()
    servers.value = list.map((item) => ({
      serverId: item.serverId,
      description: item.description,
    }))
    if (servers.value.length === 1) {
      form.serverId = servers.value[0].serverId
    }
  } catch {
    servers.value = []
    serversError.value = t('login.fetchServersFailed')
  } finally {
    serversLoading.value = false
  }
}

async function handleSubmit() {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) {
    shake(formRef.value.$el)
    return
  }

  submitting.value = true
  try {
    await auth.login({
      serverId: form.serverId,
      username: form.username.trim(),
      password: form.password,
    })
    ElMessage.success(t('login.success'))
    router.replace(redirectTarget())
  } catch {
    // 错误提示由 Axios 拦截器统一用 ElMessage 展示后端 message
  } finally {
    submitting.value = false
  }
}

onMounted(async () => {
  await loadServers()
  await autofocusFirstField()
})
</script>

<template>
  <div class="login-page">
    <div class="login-locale">
      <el-button size="small" round @click="toggleLocale">
        {{ locale === 'en-US' ? '中文' : 'English' }}
      </el-button>
    </div>

    <el-card class="login-card" shadow="never">
      <div class="login-head">
        <span class="login-brand__mark">i</span>
        <h1 class="login-title">{{ t('common.appName') }}</h1>
        <p class="login-subtitle">{{ t('login.subtitle') }}</p>
      </div>

      <el-alert
        v-if="serversError"
        :title="serversError"
        type="warning"
        show-icon
        :closable="false"
        class="login-alert"
      >
        <template #default>
          <el-button link type="primary" @click="loadServers">
            {{ t('common.reload') }}
          </el-button>
        </template>
      </el-alert>

      <el-form
        ref="formRef"
        class="login-form"
        :model="form"
        :rules="rules"
        :validate-on-rule-change="false"
        label-position="top"
        hide-required-asterisk
        @submit.prevent="handleSubmit"
      >
        <el-form-item prop="serverId">
          <template #label>
            <span class="field-title">
              <el-icon><Monitor /></el-icon>{{ t('login.server') }}
            </span>
          </template>
          <ServerSelect
            ref="serverSelectRef"
            v-model="form.serverId"
            :options="servers"
            :loading="serversLoading"
            :placeholder="t('login.serverPlaceholder')"
            width="100%"
          />
        </el-form-item>

        <el-form-item prop="username">
          <template #label>
            <span class="field-title">
              <el-icon><User /></el-icon>{{ t('login.username') }}
            </span>
          </template>
          <el-input
            ref="usernameInputRef"
            v-model="form.username"
            :placeholder="t('login.usernamePlaceholder')"
            autocomplete="username"
            :disabled="submitting"
          />
        </el-form-item>

        <el-form-item prop="password">
          <template #label>
            <span class="field-title">
              <el-icon><Lock /></el-icon>{{ t('login.password') }}
            </span>
          </template>
          <el-input
            v-model="form.password"
            type="password"
            show-password
            :placeholder="t('login.passwordPlaceholder')"
            autocomplete="current-password"
            :disabled="submitting"
            @keydown="handlePasswordKey"
            @keyup="handlePasswordKey"
            @blur="capsLock = false"
          />
          <div v-if="capsLock" class="caps-lock-hint" role="status" aria-live="polite">
            <el-icon><WarnTriangleFilled /></el-icon>
            {{ t('login.capsLockOn') }}
          </div>
        </el-form-item>

        <el-button
          type="primary"
          native-type="submit"
          :loading="submitting"
          class="login-submit"
        >
          {{ t('login.submit') }}
        </el-button>
      </el-form>

      <p class="login-footer">{{ t('login.footer') }}</p>
    </el-card>
  </div>
</template>

<style scoped>
.login-page {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 100vh;
  padding: 24px;
  overflow: hidden;
  background-color: var(--app-bg);
  background-image:
    radial-gradient(circle at 15% 20%, var(--app-primary-soft), transparent 42%),
    radial-gradient(circle at 85% 75%, var(--app-primary-soft), transparent 38%),
    linear-gradient(var(--app-border-light) 1px, transparent 1px),
    linear-gradient(90deg, var(--app-border-light) 1px, transparent 1px);
  background-size: 100% 100%, 100% 100%, 44px 44px, 44px 44px;
}

.login-locale {
  position: absolute;
  top: 20px;
  right: 24px;
}

.login-card {
  position: relative;
  width: 420px;
  max-width: 100%;
  border-radius: var(--app-radius-lg);
  background: var(--app-card-bg);
  box-shadow: var(--app-shadow-md);
}

.login-head {
  margin-bottom: 16px;
  text-align: center;
}

.login-brand__mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 44px;
  border-radius: var(--app-radius-lg);
  background: var(--app-primary);
  color: var(--app-text-on-primary);
  font-size: var(--app-font-xl);
  font-weight: 700;
}

.login-title {
  margin: 12px 0 6px;
  color: var(--app-text);
  font-size: var(--app-font-xl);
  font-weight: 700;
  line-height: 1.35;
  word-break: keep-all;
}

.login-subtitle {
  margin: 0;
  color: var(--app-text-muted);
  font-size: var(--app-font-sm);
}

.login-alert {
  margin-bottom: 12px;
}

.field-title {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: var(--app-text);
  font-weight: 600;
}

.required {
  color: var(--el-color-danger);
  font-weight: 700;
}

.login-submit {
  width: 100%;
  margin-top: 4px;
}

.caps-lock-hint {
  display: flex;
  align-items: center;
  gap: 4px;
  margin-top: 4px;
  padding: 2px 8px;
  border-radius: var(--app-radius-sm);
  background: color-mix(in srgb, var(--app-warning) 14%, transparent);
  color: var(--app-text);
  font-size: var(--app-font-xs);
  line-height: 1.5;
}

.caps-lock-hint .el-icon {
  color: var(--app-warning);
  flex-shrink: 0;
}

.login-footer {
  margin: 14px 0 0;
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
  line-height: 1.6;
  text-align: center;
}
</style>
