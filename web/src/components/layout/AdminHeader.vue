<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import type { Component } from 'vue'
import {
  ArrowDown,
  Brush,
  Check,
  Expand,
  Fold,
  FullScreen,
  HomeFilled,
  Moon,
  Search,
  Sunny,
  SwitchButton,
  User,
} from '@element-plus/icons-vue'
import TokenCountdown from '../TokenCountdown.vue'
import type { ThemeColorOption } from '../../composables/useTheme'

/**
 * 顶栏：折叠按钮、面包屑、全局搜索、主题 / 语言 / 全屏、会话倒计时与用户菜单。
 * 状态由 AdminLayout 持有，这里通过 props 接收、用 emits 请求变更。
 */
interface Props {
  collapsed: boolean
  isFullscreen: boolean
  isDark: boolean
  themeColor: string
  themeColors: ThemeColorOption[]
  currentTitle: string
  currentIcon: Component | null
  locale: string
  servers: string[]
  username: string
  serverId: string
  userInitial: string
}

defineProps<Props>()

const emit = defineEmits<{
  'toggle-collapsed': []
  'open-palette': []
  'toggle-fullscreen': []
  'set-theme-color': [name: string]
  'toggle-theme': []
  'toggle-locale': []
  'user-command': [command: string]
}>()

const { t } = useI18n()

function handleThemeColor(name: string): void {
  emit('set-theme-color', name)
}

function handleUserCommand(command: string): void {
  emit('user-command', command)
}
</script>

<template>
  <el-header class="app-header">
    <div class="header-left">
      <el-tooltip
        :content="collapsed ? t('header.expand') : t('header.collapse')"
        placement="bottom"
      >
        <button
          type="button"
          class="header-action-btn"
          :aria-label="collapsed ? t('header.expand') : t('header.collapse')"
          @click="emit('toggle-collapsed')"
        >
          <el-icon :size="18"><component :is="collapsed ? Expand : Fold" /></el-icon>
        </button>
      </el-tooltip>

      <el-breadcrumb separator="/" class="breadcrumb">
        <el-breadcrumb-item :to="{ name: 'servers' }">
          <span class="breadcrumb-link">
            <el-icon><HomeFilled /></el-icon>
            <span>{{ t('header.home') }}</span>
          </span>
        </el-breadcrumb-item>
        <el-breadcrumb-item v-if="currentTitle">
          <span class="breadcrumb-link">
            <el-icon v-if="currentIcon"><component :is="currentIcon" /></el-icon>
            <span>{{ currentTitle }}</span>
          </span>
        </el-breadcrumb-item>
      </el-breadcrumb>
    </div>

    <div class="header-right">
      <button
        type="button"
        class="header-search"
        :aria-label="t('commandPalette.open')"
        @click="emit('open-palette')"
      >
        <el-icon :size="14"><Search /></el-icon>
        <kbd class="header-search__kbd">Ctrl K</kbd>
      </button>

      <el-tooltip :content="t('header.themeColor')" placement="bottom">
        <el-dropdown trigger="click" @command="handleThemeColor">
          <button type="button" class="header-action-btn" :aria-label="t('header.themeColor')">
            <el-icon :size="16"><Brush /></el-icon>
          </button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item
                v-for="option in themeColors"
                :key="option.name"
                :command="option.name"
              >
                <span class="theme-color-dot" :class="`theme-color-dot--${option.name}`" />
                <span :class="{ 'theme-active': themeColor === option.name }">
                  {{ t(option.labelKey) }}
                </span>
                <el-icon v-if="themeColor === option.name" class="theme-checked">
                  <Check />
                </el-icon>
              </el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </el-tooltip>

      <el-tooltip :content="isDark ? t('header.light') : t('header.dark')" placement="bottom">
        <button
          type="button"
          class="header-action-btn"
          :aria-label="isDark ? t('header.light') : t('header.dark')"
          @click="emit('toggle-theme')"
        >
          <el-icon :size="16"><component :is="isDark ? Sunny : Moon" /></el-icon>
        </button>
      </el-tooltip>

      <el-tooltip :content="t('header.language')" placement="bottom">
        <button
          type="button"
          class="header-action-btn header-locale"
          :aria-label="t('header.language')"
          @click="emit('toggle-locale')"
        >
          <span>{{ locale === 'en-US' ? 'EN' : '中文' }}</span>
        </button>
      </el-tooltip>

      <el-tooltip
        :content="isFullscreen ? t('header.exitFullscreen') : t('header.fullscreen')"
        placement="bottom"
      >
        <button
          type="button"
          class="header-action-btn"
          :aria-label="isFullscreen ? t('header.exitFullscreen') : t('header.fullscreen')"
          @click="emit('toggle-fullscreen')"
        >
          <el-icon :size="16"><FullScreen /></el-icon>
        </button>
      </el-tooltip>

      <el-tooltip placement="bottom">
        <template #content>
          <div v-for="server in servers" :key="server">{{ server }}</div>
          <div v-if="!servers.length">-</div>
        </template>
        <span class="header-meta managed-count">
          {{ t('header.managedServers') }} {{ servers.length }}
        </span>
      </el-tooltip>

      <TokenCountdown />

      <el-dropdown trigger="click" @command="handleUserCommand">
        <span class="user-dropdown">
          <el-avatar :size="26" class="user-avatar">{{ userInitial }}</el-avatar>
          <span class="header-user-name">{{ username || '-' }}</span>
          <el-icon :size="12"><ArrowDown /></el-icon>
        </span>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item disabled>
              <div class="user-meta">
                <div class="user-meta-name">{{ username || '-' }}</div>
                <div class="user-meta-sub">
                  {{ t('header.loginServer') }}: {{ serverId || '-' }}
                </div>
                <div class="user-meta-sub">
                  {{ t('header.managedServers') }}: {{ servers.join(', ') || '-' }}
                </div>
              </div>
            </el-dropdown-item>
            <el-dropdown-item command="profile">
              <el-icon><User /></el-icon>{{ t('header.profile') }}
            </el-dropdown-item>
            <el-dropdown-item divided command="logout">
              <el-icon><SwitchButton /></el-icon>{{ t('header.logout') }}
            </el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>
    </div>
  </el-header>
</template>

<style scoped>
.breadcrumb-link {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.breadcrumb-link .el-icon {
  font-size: var(--app-font-md);
}

.header-locale {
  width: auto;
  gap: 2px;
  padding: 0 8px;
  font-size: var(--app-font-sm);
}

.header-search {
  display: inline-flex;
  flex-shrink: 0;
  align-items: center;
  gap: 6px;
  height: 30px;
  padding: 0 8px;
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius-md);
  background: var(--app-hover-bg);
  color: var(--app-text-muted);
  font: inherit;
  font-size: var(--app-font-xs);
  cursor: pointer;
  transition:
    border-color var(--app-transition-fast),
    color var(--app-transition-fast),
    background var(--app-transition-fast);
}

.header-search:hover {
  border-color: var(--app-primary);
  background: var(--app-card-bg);
  color: var(--app-primary);
}

.header-search__kbd {
  padding: 0 4px;
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius-sm);
  background: var(--app-card-bg);
  color: var(--app-text-muted);
  font-family: inherit;
  font-size: 11px;
  line-height: 16px;
}

.theme-color-dot {
  display: inline-block;
  width: 14px;
  height: 14px;
  border-radius: 50%;
  margin-right: 8px;
  vertical-align: middle;
  border: 1px solid var(--app-border);
}

.theme-active {
  font-weight: 600;
}

.theme-checked {
  margin-left: auto;
  font-size: var(--app-font-md);
  color: var(--app-primary);
}

.header-user {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.user-avatar {
  background: var(--app-primary);
  color: var(--app-text-on-primary);
  font-size: var(--app-font-xs);
  flex-shrink: 0;
}

.header-user-name {
  max-width: 100px;
  overflow: hidden;
  font-size: var(--app-font-sm);
  color: var(--app-text-secondary);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.header-meta {
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
  white-space: nowrap;
}

.managed-count {
  cursor: default;
}

.user-dropdown {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 4px 8px;
  border-radius: var(--app-radius-md);
  cursor: pointer;
  color: var(--app-text-secondary);
  transition: background var(--app-transition-fast);
}

.user-dropdown:hover {
  background: var(--app-hover-bg);
}

.user-meta {
  line-height: 1.6;
}

.user-meta-name {
  font-weight: 600;
  color: var(--app-text);
}

.user-meta-sub {
  font-size: var(--app-font-xs);
  color: var(--app-text-muted);
}

@media (max-width: 1439px) {
  .header-user-name {
    display: none;
  }
}

@media (max-width: 1200px) {
  .header-search__kbd {
    display: none;
  }
}

@media (max-width: 768px) {
  .header-user {
    gap: 4px;
  }
}
</style>
