<script setup lang="ts">
import { computed, nextTick, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import type { FormInstance } from 'element-plus'
import type { AccessMenuNode, BatchAccessGrantPayload } from '../../api/access'
import { CAPS, SUBJECT_TYPES, setExpiry, useAccessLabels } from '../../composables/useAccessLabels'
import { menuTitle } from '../../utils/accessMenu'
import { useFormFeedback } from '../../composables/useFormFeedback'

/**
 * 批量授权对话框：多主体 + 多菜单，提交时只抛 payload。
 */
interface Props {
  submitting?: boolean
  menuOptions: AccessMenuNode[]
  initialSubjectType?: string
  initialMenuKeys?: string[]
}

const props = withDefaults(defineProps<Props>(), {
  submitting: false,
  initialSubjectType: 'USER',
  initialMenuKeys: () => [],
})

const emit = defineEmits<{
  submit: [payload: BatchAccessGrantPayload]
}>()

const visible = defineModel<boolean>('visible', { default: false })

const { t, te } = useI18n()
const { subjectTypeLabel, capLabel } = useAccessLabels()

const formRef = ref<FormInstance>()
const { shake } = useFormFeedback()

const form = reactive({
  subjectType: 'USER',
  subjectIds: [] as string[],
  menuKeys: [] as string[],
  cap: 'USE',
  reason: '',
  expiryAt: null as Date | null,
})

function titleOf(node: AccessMenuNode): string {
  return menuTitle(node, t, te)
}

// 多选数组：至少一项，且忽略仅含空白的输入。
function arrayRequired(message: string) {
  return {
    validator: (_rule: unknown, value: unknown, callback: (error?: Error) => void) => {
      const items = Array.isArray(value) ? value.filter((item) => String(item).trim()) : []
      if (items.length) callback()
      else callback(new Error(message))
    },
    trigger: 'change',
  }
}

const rules = computed(() => ({
  subjectType: [
    { required: true, message: t('access.validation.subjectTypeRequired'), trigger: 'change' },
  ],
  subjectIds: [arrayRequired(t('access.validation.subjectIdsRequired'))],
  menuKeys: [arrayRequired(t('access.validation.menuKeysRequired'))],
  cap: [{ required: true, message: t('access.validation.capRequired'), trigger: 'change' }],
  reason: [{ required: true, message: t('access.validation.reasonRequired'), trigger: 'blur' }],
}))

watch(visible, (open) => {
  if (!open) return
  form.subjectType = props.initialSubjectType || 'USER'
  form.subjectIds = []
  form.menuKeys = [...props.initialMenuKeys]
  form.cap = 'USE'
  form.reason = ''
  form.expiryAt = null
  nextTick(() => formRef.value?.clearValidate())
})

async function handleSubmit(): Promise<void> {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) {
    shake(formRef.value?.$el)
    return
  }

  const subjectIds = form.subjectIds.map((id) => String(id).trim()).filter(Boolean)
  const menuKeys = form.menuKeys.map((key) => String(key).trim()).filter(Boolean)

  const payload: BatchAccessGrantPayload = {
    subjectType: form.subjectType,
    subjectIds,
    menuKeys,
    cap: form.cap,
    reason: form.reason.trim(),
  }
  if (form.expiryAt) {
    payload.expiryAt = new Date(form.expiryAt).toISOString()
  }
  emit('submit', payload)
}
</script>

<template>
  <el-dialog
    v-model="visible"
    :title="t('access.batch.title')"
    width="640px"
    :close-on-click-modal="false"
    :close-on-press-escape="!submitting"
    :show-close="!submitting"
  >
    <el-form
      id="batch-grant-form"
      ref="formRef"
      v-loading="submitting"
      :model="form"
      :rules="rules"
      :validate-on-rule-change="false"
      label-position="top"
      scroll-to-error
      @submit.prevent="handleSubmit"
    >
      <el-form-item :label="t('access.dialog.subjectType')" prop="subjectType">
        <el-select v-model="form.subjectType" class="full-width" :disabled="submitting">
          <el-option
            v-for="type in SUBJECT_TYPES"
            :key="type"
            :label="subjectTypeLabel(type)"
            :value="type"
          />
        </el-select>
      </el-form-item>

      <el-form-item :label="t('access.batch.subjectIds')" prop="subjectIds">
        <el-select
          v-model="form.subjectIds"
          class="full-width"
          multiple
          filterable
          allow-create
          default-first-option
          :placeholder="t('access.batch.subjectIdsPlaceholder')"
          :disabled="submitting"
        />
      </el-form-item>

      <el-form-item :label="t('access.batch.menuKeys')" prop="menuKeys">
        <el-select
          v-model="form.menuKeys"
          class="full-width"
          multiple
          filterable
          allow-create
          default-first-option
          :placeholder="t('access.batch.menuKeysPlaceholder')"
          :disabled="submitting"
        >
          <el-option :label="t('access.dialog.menuAll')" value="*" />
          <el-option
            v-for="node in menuOptions"
            :key="node.menuKey"
            :label="`${titleOf(node)} (${node.menuKey})`"
            :value="node.menuKey"
          />
        </el-select>
      </el-form-item>

      <el-form-item :label="t('access.dialog.cap')" prop="cap">
        <el-select v-model="form.cap" class="full-width" :disabled="submitting">
          <el-option v-for="item in CAPS" :key="item" :label="capLabel(item)" :value="item" />
        </el-select>
      </el-form-item>

      <el-form-item :label="t('access.dialog.reason')" prop="reason">
        <el-input
          v-model="form.reason"
          :placeholder="t('access.dialog.reasonPlaceholder')"
          maxlength="200"
          show-word-limit
          :disabled="submitting"
        />
      </el-form-item>

      <el-form-item :label="t('access.dialog.expiryAt')" prop="expiryAt">
        <div class="expiry-field">
          <el-date-picker
            v-model="form.expiryAt"
            type="datetime"
            class="full-width"
            :placeholder="t('access.dialog.expiryPlaceholder')"
            :disabled="submitting"
          />
          <div class="expiry-quick">
            <el-button size="small" :disabled="submitting" @click="setExpiry(form, null)">
              {{ t('access.expiry.permanent') }}
            </el-button>
            <el-button size="small" :disabled="submitting" @click="setExpiry(form, 7)">
              {{ t('access.expiry.inDays', { days: 7 }) }}
            </el-button>
            <el-button size="small" :disabled="submitting" @click="setExpiry(form, 30)">
              {{ t('access.expiry.inDays', { days: 30 }) }}
            </el-button>
          </div>
        </div>
      </el-form-item>
    </el-form>

    <template #footer>
      <el-button :disabled="submitting" @click="visible = false">
        {{ t('common.cancel') }}
      </el-button>
      <el-button type="primary" native-type="submit" form="batch-grant-form" :loading="submitting">
        {{ t('access.batch.submit') }}
      </el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.full-width {
  width: 100%;
}

.expiry-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
  width: 100%;
}

.expiry-quick {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
</style>
