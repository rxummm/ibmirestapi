<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage, type FormInstance } from 'element-plus'
import { useAuthStore } from '../../stores/auth'
import { resetPassword } from '../../api/servers'
import ServerSelect from '../../components/ServerSelect.vue'
import { useFormFeedback } from '../../composables/useFormFeedback'

const { t } = useI18n()
const auth = useAuthStore()

const formRef = ref<FormInstance>()
const { shake } = useFormFeedback()
const submitting = ref<boolean>(false)

// 管理 token 覆盖所有已注册服务器，这里只展示 token 允许的服务器。
const serverOptions = computed(() => auth.servers.map((serverId) => ({ serverId })))

const form = reactive({
  serverId: auth.admin?.serverId || auth.servers[0] || '',
  username: '',
  newPassword: '',
  confirmPassword: '',
  reason: '',
  forceChangeAtNextLogin: true,
})

const rules = computed(() => ({
  serverId: [{ required: true, message: t('validation.serverRequired'), trigger: 'change' }],
  username: [{ required: true, message: t('validation.targetUsernameRequired'), trigger: 'blur' }],
  newPassword: [{ required: true, message: t('validation.newPasswordRequired'), trigger: 'blur' }],
  confirmPassword: [
    { required: true, message: t('validation.confirmPasswordRequired'), trigger: 'blur' },
    {
      trigger: ['blur', 'change'],
      validator: (_rule: unknown, value: unknown, callback: (error?: Error) => void) => {
        if (value !== form.newPassword) {
          callback(new Error(t('validation.passwordMismatch')))
          return
        }
        callback()
      },
    },
  ],
}))

async function handleSubmit(): Promise<void> {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) {
    shake(formRef.value.$el)
    return
  }

  submitting.value = true
  try {
    const res = await resetPassword(form.serverId, form.username.trim(), {
      newPassword: form.newPassword,
      confirmPassword: form.confirmPassword,
      reason: form.reason.trim(),
      forceChangeAtNextLogin: form.forceChangeAtNextLogin,
    })
    const data =
      res !== null && typeof res === 'object'
        ? (res as { data?: { message?: unknown } }).data
        : undefined
    ElMessage.success(
      typeof data?.message === 'string' && data.message ? data.message : t('password.resetSuccess'),
    )
    formRef.value.resetFields()
  } catch {
    // 错误提示由 Axios 拦截器统一展示后端 message
  } finally {
    submitting.value = false
  }
}

function handleReset(): void {
  formRef.value?.resetFields()
}
</script>

<template>
  <div class="page-container">
    <el-card class="reset-card" shadow="never">
      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        :validate-on-rule-change="false"
        label-width="150px"
        label-position="right"
        @submit.prevent="handleSubmit"
      >
        <el-form-item :label="t('password.server')" prop="serverId">
          <ServerSelect
            v-model="form.serverId"
            :options="serverOptions"
            :disabled="submitting"
            :empty-text="t('server.noManaged')"
          />
        </el-form-item>

        <el-form-item :label="t('password.targetUsername')" prop="username">
          <el-input
            v-model="form.username"
            :placeholder="t('password.usernamePlaceholder')"
            autocomplete="off"
            :disabled="submitting"
          />
        </el-form-item>

        <el-form-item :label="t('password.newPassword')" prop="newPassword">
          <el-input
            v-model="form.newPassword"
            type="password"
            show-password
            :placeholder="t('password.newPasswordPlaceholder')"
            autocomplete="new-password"
            :disabled="submitting"
          />
        </el-form-item>

        <el-form-item :label="t('password.confirmPassword')" prop="confirmPassword">
          <el-input
            v-model="form.confirmPassword"
            type="password"
            show-password
            :placeholder="t('password.confirmPasswordPlaceholder')"
            autocomplete="new-password"
            :disabled="submitting"
          />
        </el-form-item>

        <el-form-item :label="t('password.reason')" prop="reason">
          <el-input
            v-model="form.reason"
            :placeholder="t('password.reasonPlaceholder')"
            maxlength="200"
            show-word-limit
            :disabled="submitting"
          />
        </el-form-item>

        <el-form-item :label="t('password.nextLogin')">
          <el-checkbox v-model="form.forceChangeAtNextLogin" :disabled="submitting">
            {{ t('password.forceChange') }}
          </el-checkbox>
        </el-form-item>

        <el-form-item>
          <el-button type="primary" native-type="submit" :loading="submitting">
            {{ t('password.submit') }}
          </el-button>
          <el-button :disabled="submitting" @click="handleReset">
            {{ t('common.clear') }}
          </el-button>
        </el-form-item>
      </el-form>
    </el-card>
  </div>
</template>

<style scoped>
.reset-card {
  max-width: 720px;
}
</style>
