<script setup lang="ts">
import { defineAsyncComponent, onBeforeUnmount, onMounted, ref, shallowRef } from 'vue'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import type { IDomEditor, IEditorConfig, IToolbarConfig } from '@wangeditor/editor'
import '@wangeditor/editor/dist/css/style.css'
import { STORAGE_KEYS } from '../../constants/storageKeys'
import { readString, writeString } from '../../utils/storage'

// wangEditor 体积较大：异步组件只在帮助页真正渲染时加载，不进入首屏 chunk。
const Editor = defineAsyncComponent(() =>
  import('@wangeditor/editor-for-vue').then((module) => module.Editor),
)
const Toolbar = defineAsyncComponent(() =>
  import('@wangeditor/editor-for-vue').then((module) => module.Toolbar),
)

defineOptions({ name: 'help' })

const { t } = useI18n()

const html = ref<string>('')
// wangEditor 实例必须是 shallowRef，深层响应式会破坏内部状态。
const editorRef = shallowRef<IDomEditor | null>(null)
const toolbarConfig: Partial<IToolbarConfig> = {}
const editorConfig: Partial<IEditorConfig> = { placeholder: t('help.placeholder') }

function handleCreated(editor: IDomEditor): void {
  editorRef.value = editor
}

/** 内容只保存在 localStorage，没有后端接口。 */
function save(): void {
  writeString(STORAGE_KEYS.helpContent, html.value)
  ElMessage.success(t('help.saved'))
}

function clear(): void {
  html.value = ''
  writeString(STORAGE_KEYS.helpContent, '')
}

onMounted(() => {
  html.value = readString(STORAGE_KEYS.helpContent, '') || ''
})

onBeforeUnmount(() => {
  editorRef.value?.destroy()
  editorRef.value = null
})
</script>

<template>
  <div class="page-container">
    <el-card shadow="never">
      <template #header>
        <div class="card-header">
          <span class="card-title">{{ t('help.title') }}</span>
          <div class="header-actions">
            <el-button plain @click="clear">{{ t('help.clear') }}</el-button>
            <el-button type="primary" @click="save">{{ t('help.save') }}</el-button>
          </div>
        </div>
      </template>

      <p class="help-hint">{{ t('help.hint') }}</p>

      <div class="editor-wrapper">
        <Toolbar
          :editor="editorRef"
          :default-config="toolbarConfig"
          mode="default"
          class="editor-toolbar"
        />
        <div class="editor-content">
          <Editor
            v-model="html"
            :default-config="editorConfig"
            mode="default"
            @on-created="handleCreated"
          />
        </div>
      </div>
    </el-card>
  </div>
</template>

<style scoped>
.card-title {
  color: var(--app-text);
  font-size: var(--app-font-lg);
  font-weight: 600;
}

.help-hint {
  margin: 0 0 12px;
  color: var(--app-text-muted);
  font-size: var(--app-font-sm);
}

.editor-wrapper {
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius-md);
  overflow: hidden;
}

.editor-toolbar {
  border-bottom: 1px solid var(--app-border);
}

.editor-content {
  height: 420px;
  overflow-y: hidden;
}

.editor-content :deep(.w-e-text-container) {
  height: 100%;
}
</style>
