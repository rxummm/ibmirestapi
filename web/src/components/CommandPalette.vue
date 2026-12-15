<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch, type Component } from 'vue'
import { useRouter, type RouteLocationRaw } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { Document, Monitor, Right, Search, User } from '@element-plus/icons-vue'
import { fetchClients } from '../api/clients'
import { MENU_ICONS } from '../constants/menuIcons'

/**
 * 命令面板（Ctrl+K / Cmd+K）：
 * 搜索页面、服务器、客户端，键盘上下选择、回车跳转、Esc 关闭。
 */
interface Props {
  modelValue?: boolean
  /** 当前管理员可管理的服务器 ID 列表 */
  servers?: string[]
}

interface PaletteItem {
  id: string
  label: string
  icon: Component
  keywords: string[]
  path: RouteLocationRaw
}

/** 过滤后重新编号的条目：index 已分配，供上下键使用。 */
interface IndexedPaletteItem extends PaletteItem {
  index: number
}

interface PaletteGroup {
  key: string
  titleKey: string
  items: PaletteItem[]
}

interface IndexedPaletteGroup {
  key: string
  titleKey: string
  items: IndexedPaletteItem[]
}

/** 客户端列表接口的宽松行类型（后端字段为大写列名之外的 camelCase）。 */
interface ClientRow {
  clientId?: string
  scopes?: string[]
  servers?: string[]
}

const props = withDefaults(defineProps<Props>(), {
  modelValue: false,
  servers: () => [],
})

const emit = defineEmits<{
  'update:modelValue': [value: boolean]
}>()
const router = useRouter()
const { t } = useI18n()

const inputRef = ref<HTMLInputElement | null>(null)
const query = ref<string>('')
const activeIndex = ref<number>(0)

/* ---------------- 数据来源 ---------------- */
const clients = ref<ClientRow[]>([])
let clientsController: AbortController | null = null

const pageItems = computed<PaletteItem[]>(() => {
  const seen = new Set<string>()
  return router
    .getRoutes()
    .filter((item) => {
      if (!item.path.startsWith('/admin') || !item.meta?.titleKey || item.meta?.hideTags) {
        return false
      }
      if (seen.has(item.path)) return false
      seen.add(item.path)
      return true
    })
    .map((item) => ({
      id: `page:${item.path}`,
      label: t(item.meta.titleKey as string),
      icon: MENU_ICONS[item.meta.icon as string] || Document,
      keywords: [item.path, item.meta.titleKey as string],
      path: item.path,
    }))
    .sort((a, b) => a.label.localeCompare(b.label))
})

const serverItems = computed<PaletteItem[]>(() =>
  (props.servers || [])
    .filter(Boolean)
    .map((server) => ({
      id: `server:${server}`,
      label: String(server),
      icon: Monitor,
      keywords: [String(server)],
      path: { name: 'servers', query: { keyword: String(server) } },
    })),
)

const clientItems = computed<PaletteItem[]>(() =>
  clients.value
    .filter((client): client is ClientRow & { clientId: string } => Boolean(client?.clientId))
    .map((client) => ({
      id: `client:${client.clientId}`,
      label: String(client.clientId),
      icon: User,
      keywords: [client.clientId, ...(client.scopes || []), ...(client.servers || [])],
      path: { name: 'clients', query: { keyword: String(client.clientId) } },
    })),
)

const groups = computed<PaletteGroup[]>(() => [
  { key: 'page', titleKey: 'commandPalette.groups.page', items: pageItems.value },
  { key: 'server', titleKey: 'commandPalette.groups.server', items: serverItems.value },
  { key: 'client', titleKey: 'commandPalette.groups.client', items: clientItems.value },
])

/* ---------------- 搜索与键盘选择 ---------------- */
function matches(item: PaletteItem, text: string): boolean {
  if (!text) return true
  const haystack = [item.label, ...(item.keywords || [])].join(' ').toLowerCase()
  return haystack.includes(text)
}

/** 给过滤后的条目分配跨分组的连续序号，供上下键使用。 */
const visibleGroups = computed<IndexedPaletteGroup[]>(() => {
  let index = 0
  return groups.value
    .map((group) => {
      const items = group.items
        .filter((item) => matches(item, query.value.trim().toLowerCase()))
        .map((item) => ({ ...item, index: index++ }))
      return { ...group, items }
    })
    .filter((group) => group.items.length)
})

const flatItems = computed<IndexedPaletteItem[]>(() =>
  visibleGroups.value.flatMap((group) => group.items),
)

watch(flatItems, () => {
  activeIndex.value = 0
})

function move(step: number): void {
  const count = flatItems.value.length
  if (!count) return
  activeIndex.value = (activeIndex.value + step + count) % count
}

function chooseActive(): void {
  const item = flatItems.value.find((entry) => entry.index === activeIndex.value)
  if (item) select(item)
}

function select(item: PaletteItem): void {
  close()
  router.push(item.path).catch(() => {})
}

function close(): void {
  emit('update:modelValue', false)
}

function handleKeydown(event: KeyboardEvent): void {
  if (event.key === 'ArrowDown') {
    event.preventDefault()
    move(1)
  } else if (event.key === 'ArrowUp') {
    event.preventDefault()
    move(-1)
  } else if (event.key === 'Enter') {
    event.preventDefault()
    chooseActive()
  } else if (event.key === 'Escape') {
    event.preventDefault()
    close()
  } else if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k') {
    event.preventDefault()
    event.stopPropagation()
    close()
  }
}

/* ---------------- 打开时加载客户端 ---------------- */
async function loadClients(): Promise<void> {
  if (clients.value.length) return
  clientsController?.abort()
  const controller = new AbortController()
  clientsController = controller
  try {
    const data = await fetchClients({ signal: controller.signal })
    if (controller.signal.aborted) return
    clients.value = Array.isArray(data) ? data : []
  } catch {
    if (!controller.signal.aborted) clients.value = []
  }
}

let previousOverflow = ''

watch(
  () => props.modelValue,
  async (open: boolean) => {
    if (open) {
      previousOverflow = document.body.style.overflow
      document.body.style.overflow = 'hidden'
      query.value = ''
      activeIndex.value = 0
      await nextTick()
      inputRef.value?.focus()
      loadClients()
    } else {
      document.body.style.overflow = previousOverflow || ''
      clientsController?.abort()
    }
  },
  { immediate: true },
)

onBeforeUnmount(() => {
  clientsController?.abort()
  document.body.style.overflow = previousOverflow || ''
})
</script>

<template>
  <Teleport to="body">
    <Transition name="command-fade">
      <div v-if="modelValue" class="command-overlay" @click.self="close">
        <div
          class="command-panel"
          role="dialog"
          aria-modal="true"
          :aria-label="t('commandPalette.title')"
          @keydown="handleKeydown"
        >
          <div class="command-search">
            <el-icon class="command-search__icon"><Search /></el-icon>
            <input
              ref="inputRef"
              v-model="query"
              class="command-search__input"
              type="text"
              autocomplete="off"
              spellcheck="false"
              :placeholder="t('commandPalette.placeholder')"
            />
            <kbd class="command-search__esc">Esc</kbd>
          </div>

          <div class="command-list" role="listbox" :aria-label="t('commandPalette.results')">
            <div
              v-for="group in visibleGroups"
              :key="group.key"
              class="command-group"
              role="group"
              :aria-label="t(group.titleKey)"
            >
              <div class="command-group__title">{{ t(group.titleKey) }}</div>
              <button
                v-for="item in group.items"
                :key="item.id"
                type="button"
                role="option"
                class="command-item"
                :class="{ 'is-active': item.index === activeIndex }"
                :aria-selected="item.index === activeIndex"
                @mouseenter="activeIndex = item.index"
                @click="select(item)"
              >
                <el-icon class="command-item__icon"><component :is="item.icon" /></el-icon>
                <span class="command-item__label">{{ item.label }}</span>
                <el-icon v-if="item.index === activeIndex" class="command-item__enter">
                  <Right />
                </el-icon>
              </button>
            </div>

            <div v-if="!flatItems.length" class="command-empty">
              {{ t('commandPalette.empty') }}
            </div>
          </div>

          <div class="command-footer">
            <span class="command-hint">
              <kbd>↑</kbd><kbd>↓</kbd>{{ t('commandPalette.hint.navigate') }}
            </span>
            <span class="command-hint">
              <kbd>Enter</kbd>{{ t('commandPalette.hint.open') }}
            </span>
            <span class="command-hint">
              <kbd>Esc</kbd>{{ t('commandPalette.hint.close') }}
            </span>
          </div>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.command-overlay {
  position: fixed;
  inset: 0;
  z-index: calc(var(--app-z-context-menu) + 1);
  display: flex;
  justify-content: center;
  align-items: flex-start;
  padding: 12vh 16px 16px;
  background: color-mix(in srgb, var(--app-text) 45%, transparent);
  backdrop-filter: blur(2px);
}

.command-panel {
  display: flex;
  flex-direction: column;
  width: 100%;
  max-width: 620px;
  max-height: 70vh;
  overflow: hidden;
  background: var(--app-card-bg);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius-lg);
  box-shadow: var(--app-shadow-md);
}

.command-search {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 14px;
  border-bottom: 1px solid var(--app-border);
}

.command-search__icon {
  color: var(--app-text-muted);
  font-size: var(--app-icon-md);
}

.command-search__input {
  flex: 1;
  min-width: 0;
  padding: 4px 0;
  border: 0;
  outline: none;
  background: transparent;
  color: var(--app-text);
  font: inherit;
  font-size: var(--app-font-md);
}

.command-search__input::placeholder {
  color: var(--app-text-muted);
}

.command-search__esc,
.command-hint kbd {
  padding: 1px 5px;
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius-sm);
  background: var(--app-hover-bg);
  color: var(--app-text-muted);
  font-family: inherit;
  font-size: 11px;
  line-height: 16px;
}

.command-list {
  flex: 1;
  min-height: 80px;
  overflow: auto;
  padding: 6px;
}

.command-group + .command-group {
  margin-top: 4px;
}

.command-group__title {
  padding: 6px 8px 4px;
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
  font-weight: 600;
  letter-spacing: 0.02em;
}

.command-item {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  padding: 7px 8px;
  border: 0;
  border-radius: var(--app-radius-sm);
  background: transparent;
  color: var(--app-text-regular);
  font: inherit;
  font-size: var(--app-font-sm);
  text-align: left;
  cursor: pointer;
}

.command-item.is-active {
  background: var(--app-primary-soft);
  color: var(--app-primary);
}

.command-item__icon {
  flex-shrink: 0;
  font-size: var(--app-icon-md);
}

.command-item__label {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.command-item__enter {
  flex-shrink: 0;
  font-size: var(--app-icon-sm);
}

.command-empty {
  padding: 24px 12px;
  color: var(--app-text-muted);
  font-size: var(--app-font-sm);
  text-align: center;
}

.command-footer {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  padding: 8px 14px;
  border-top: 1px solid var(--app-border);
  color: var(--app-text-muted);
  font-size: var(--app-font-xs);
}

.command-hint {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.command-fade-enter-active,
.command-fade-leave-active {
  transition: opacity var(--app-transition-fast);
}

.command-fade-enter-from,
.command-fade-leave-to {
  opacity: 0;
}
</style>
