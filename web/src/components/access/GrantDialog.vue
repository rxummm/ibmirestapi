<script setup lang="ts">
import { computed, nextTick, reactive, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { Menu } from '@element-plus/icons-vue'
import type { FormInstance } from 'element-plus'
import type { AccessGrantPayload, AccessMenuNode } from '../../api/access'
import { CAPS, SUBJECT_TYPES, setExpiry, useAccessLabels } from '../../composables/useAccessLabels'
import { menuTitle } from '../../utils/accessMenu'
import { useFormFeedback } from '../../composables/useFormFeedback'
import MenuTree from './MenuTree.vue'

/**
 * 新增授权对话框：表单校验由本组件负责，提交时只抛 payload。
 */
interface Props {
  submitting?: boolean
  menuOptions: AccessMenuNode[]
  menuTree: AccessMenuNode[]
  initialMenuKey?: string
}

const props = withDefaults(defineProps<Props>(), {
  submitting: false,
  initialMenuKey: '',
})

const emit = defineEmits<{
  submit: [payload: AccessGrantPayload]
}>()

const visible = defineModel<boolean>('visible', { default: false })

const { t, te } = useI18n()
const { subjectTypeLabel, capLabel } = useAccessLabels()

function titleOf(node: AccessMenuNode): string {
  return menuTitle(node, t, te)
}

const formRef = ref<FormInstance>()
const { shake } = useFormFeedback()
const menuPopoverVisible = ref<boolean>(false)

const form = reactive({
  subjectType: 'USER',
  subjectId: '',
  menuKey: '',
  cap: 'USE',
  reason: '',
  expiryAt: null as Date | null,
})

const rules = computed(() => ({
  subjectType: [
    { required: true, message: t('access.validation.subjectTypeRequired'), trigger: 'change' },
  ],
  subjectId: [
    { required: true, message: t('access.validation.subjectIdRequired'), trigger: 'blur' },
  ],
  menuKey: [
    {
      required: true,
      message: t('access.validation.menuKeyRequired'),
      trigger: ['blur', 'change'],
    },
  ],
  cap: [{ required: true, message: t('access.validation.capRequired'), trigger: 'change' }],
  reason: [{ required: true, message: t('access.validation.reasonRequired'), trigger: 'blur' }],
}))

watch(visible, (open) => {
  if (!open) return
  form.subjectType = 'USER'
  form.subjectId = ''
  form.menuKey = props.initialMenuKey
  form.cap = 'USE'
  form.reason = ''
  form.expiryAt = null
  nextTick(() => formRef.value?.clearValidate())
})

function handleMenuClick(data: AccessMenuNode): void {
  form.menuKey = data?.menuKey || ''
  menuPopoverVisible.value = false
}

async function handleSubmit(): Promise<void> {
  const valid = await formRef.value?.validate().catch(() => false)
  if (!valid) {
    shake(formRef.value?.$el)
    return
  }

  const payload: AccessGrantPayload = {
    subjectType: form.subjectType,
    subjectId: form.subjectId.trim(),
    menuKey: form.menuKey.trim(),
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
    :title="t('access.createTitle')"
    width="640px"
    :close-on-click-modal="false"
  >
    <el-form
      id="grant-form"
      ref="formRef"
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

      <el-form-item :label="t('access.dialog.subjectId')" prop="subjectId">
        <el-input
          v-model="form.subjectId"
          :placeholder="t('access.dialog.subjectIdPlaceholder')"
          :disabled="submitting"
        />
      </el-form-item>

      <el-form-item :label="t('access.dialog.menuKey')" prop="menuKey">
        <div class="menu-picker">
          <el-select
            v-model="form.menuKey"
            class="menu-picker__select"
            filterable
            allow-create
            default-first-option
            clearable
            :placeholder="t('access.dialog.menuKeyPlaceholder')"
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

          <el-popover
            v-model:visible="menuPopoverVisible"
            placement="bottom-end"
            :width="320"
            trigger="click"
          >
            <template #reference>
              <el-button
                :icon="Menu"
                :disabled="submitting"
                :aria-label="t('access.dialog.pickFromTree')"
                :title="t('access.dialog.pickFromTree')"
              />
            </template>

            <MenuTree
              :nodes="menuTree"
              :empty-text="t('access.menusEmpty')"
              @node-click="handleMenuClick"
            />
          </el-popover>
        </div>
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
      <el-button type="primary" native-type="submit" form="grant-form" :loading="submitting">
        {{ t('access.submit') }}
      </el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.full-width {
  width: 100%;
}

.menu-picker {
  display: flex;
  gap: 8px;
  width: 100%;
}

.menu-picker__select {
  flex: 1;
  min-width: 0;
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
