<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import pkg from '../../../package.json'

defineOptions({ name: 'about' })

const { t } = useI18n()

function version(name: string, section: 'dependencies' | 'devDependencies' = 'dependencies'): string {
  const raw = (pkg[section] as Record<string, string>)?.[name] || ''
  return raw.replace(/^[\^~]/, '')
}

const stack = computed(() => [
  { name: 'Vue 3', version: version('vue'), roleKey: 'about.role.vue' },
  { name: 'Vue Router', version: version('vue-router'), roleKey: 'about.role.router' },
  { name: 'Pinia', version: version('pinia'), roleKey: 'about.role.pinia' },
  { name: 'Vue I18n', version: version('vue-i18n'), roleKey: 'about.role.i18n' },
  { name: 'Element Plus', version: version('element-plus'), roleKey: 'about.role.element' },
  { name: 'ECharts', version: version('echarts'), roleKey: 'about.role.echarts' },
  { name: 'wangEditor', version: version('@wangeditor/editor'), roleKey: 'about.role.editor' },
  { name: 'Vite', version: version('vite', 'devDependencies'), roleKey: 'about.role.vite' },
  { name: 'Vitest', version: version('vitest', 'devDependencies'), roleKey: 'about.role.vitest' },
  {
    name: 'Playwright',
    version: version('@playwright/test', 'devDependencies'),
    roleKey: 'about.role.playwright',
  },
])
</script>

<template>
  <div class="page-container">
    <el-card shadow="never" class="about-card">
      <div class="about-head">
        <span class="about-mark">i</span>
        <div>
          <h2 class="about-title">{{ t('common.appName') }}</h2>
          <div class="about-version">{{ t('about.version') }} {{ pkg.version }}</div>
        </div>
      </div>

      <p class="about-desc">{{ t('about.description') }}</p>

      <el-divider />

      <div class="about-section-title">{{ t('about.techStack') }}</div>
      <el-row :gutter="12">
        <el-col v-for="item in stack" :key="item.name" :xs="24" :sm="12" :lg="8">
          <div class="stack-item">
            <div class="stack-head">
              <span class="stack-name">{{ item.name }}</span>
              <span class="stack-version">{{ item.version || '-' }}</span>
            </div>
            <div class="stack-role">{{ t(item.roleKey) }}</div>
          </div>
        </el-col>
      </el-row>
    </el-card>
  </div>
</template>

<style scoped>
.about-card {
  max-width: 960px;
}

.about-head {
  display: flex;
  align-items: center;
  gap: 14px;
}

.about-mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 48px;
  height: 48px;
  border-radius: var(--app-radius-lg);
  background: var(--app-primary);
  color: var(--app-text-on-primary);
  font-size: var(--app-font-xl);
  font-weight: 700;
}

.about-title {
  margin: 0;
  color: var(--app-text);
  font-size: var(--app-font-xl);
}

.about-version {
  margin-top: 2px;
  color: var(--app-text-muted);
  font-size: var(--app-font-sm);
}

.about-desc {
  margin: 16px 0 0;
  color: var(--app-text-secondary);
  font-size: var(--app-font-sm);
  line-height: 1.7;
}

.about-section-title {
  margin-bottom: 12px;
  color: var(--app-text);
  font-size: var(--app-font-lg);
  font-weight: 600;
}

.stack-item {
  height: 100%;
  margin-bottom: 12px;
  padding: 12px 14px;
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius-md);
  background: var(--app-hover-bg);
}

.stack-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
}

.stack-name {
  color: var(--app-text);
  font-size: var(--app-font-md);
  font-weight: 600;
}

.stack-version {
  color: var(--app-primary);
  font-family: 'Cascadia Code', Consolas, monospace;
  font-size: var(--app-font-xs);
}

.stack-role {
  margin-top: 4px;
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
}
</style>
