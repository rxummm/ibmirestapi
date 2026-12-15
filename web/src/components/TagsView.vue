<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref, watch, type Component } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { ElMessage } from 'element-plus'
import { CircleClose, Close, Refresh, Remove } from '@element-plus/icons-vue'
import NProgress from 'nprogress'
import { useTagsStore, type VisitedView } from '../stores/tags'
import { MENU_ICONS } from '../constants/menuIcons'
import { useTimeout } from '../composables/useTimeout'

const route = useRoute()
const router = useRouter()
const tagsStore = useTagsStore()
const { t, te } = useI18n()

/* ---------------- 图标：路由 meta.icon 存字符串，持久化后才不会丢 ---------------- */
function iconOf(tag: VisitedView): Component | null {
  return tag.icon ? MENU_ICONS[tag.icon] : null
}

function resolveTitle(tag: VisitedView): string {
  const key = tag.titleKey
  return key && te(key) ? t(key) : tag.title || key || ''
}

/* ---------------- 新增标签 ---------------- */
function addTag(): void {
  if (!route.name || route.meta?.hideTags || !route.meta?.titleKey) return
  tagsStore.addView({
    path: route.path,
    titleKey: route.meta.titleKey,
    icon: route.meta.icon || null,
    affix: Boolean(route.meta.affix),
    // keep-alive 的 include 匹配的是组件 name，缓存的页面都显式声明了与路由同名的 name。
    cacheName: route.meta.cached ? String(route.name) : undefined,
  })
}

/** 用当前路由表对账持久化标签（路由已删除的标签会被丢弃） */
function resolveMeta(path: string): { titleKey?: string; cacheName?: string } | null {
  const found = router.getRoutes().find((item) => item.path === path)
  if (!found) return null
  return {
    titleKey: found.meta?.titleKey,
    cacheName: found.meta?.cached ? String(found.name) : undefined,
  }
}

/* ---------------- 刷新反馈 ---------------- */
const flashingPath = ref<string>('')
const flashTimeout = useTimeout(() => {
  flashingPath.value = ''
}, 1400)
function flashTag(path: string): void {
  flashingPath.value = path
  flashTimeout.restart()
}

/**
 * 原地刷新当前标签：路由不变不会触发导航，手动跑一次进度条，
 * 等视图按新的 refreshKey 重建后结束，给用户一个明确的反馈。
 */
function refreshTag(view: { path: string }): void {
  NProgress.start()
  flashTag(view.path)
  tagsStore.refreshView(view)
  nextTick(() => NProgress.done())
}

/* ---------------- 点击 / 关闭 ---------------- */
const isActive = (path: string): boolean => route.path === path

function handleTagClick(tag: VisitedView): void {
  if (isActive(tag.path)) {
    refreshTag(tag)
  } else {
    router.push(tag.path)
  }
}

function onMiddleClick(tag: VisitedView, event: MouseEvent): void {
  if (event.button === 1) handleClose(tag)
}

function handleClose(tag: VisitedView): void {
  if (tagsStore.isAffix(tag)) return
  const next = tagsStore.closeView(tag)
  if (next && isActive(tag.path)) router.push(next)
}

/* ---------------- 右键菜单 ---------------- */
const contextMenuVisible = ref<boolean>(false)
const contextMenuLeft = ref<number>(0)
const contextMenuTop = ref<number>(0)
const selectedTag = ref<VisitedView>({ path: '' })

function openContextMenu(event: MouseEvent, tag: VisitedView): void {
  selectedTag.value = tag
  contextMenuLeft.value = Math.min(event.clientX, window.innerWidth - 168)
  contextMenuTop.value = Math.min(event.clientY, window.innerHeight - 168)
  contextMenuVisible.value = true
}
function closeContextMenu(): void {
  contextMenuVisible.value = false
}
function handleClickOutside(event: MouseEvent): void {
  if (!(event.target as HTMLElement | null)?.closest('.tags-context-menu')) closeContextMenu()
}

function refreshSelected(): void {
  refreshTag(selectedTag.value)
  ElMessage.success(t('tags.refreshDone'))
  closeContextMenu()
}

function handleRefresh(): void {
  refreshSelected()
}

function handleCloseCurrent(): void {
  if (tagsStore.isAffix(selectedTag.value)) {
    ElMessage.warning(t('tags.affixWarning'))
    closeContextMenu()
    return
  }
  const next = tagsStore.closeView(selectedTag.value)
  if (next && isActive(selectedTag.value.path)) router.push(next)
  closeContextMenu()
}

function handleCloseOthers(): void {
  const target = selectedTag.value
  tagsStore.closeOthers(target)
  // 当前页若被关掉，跳到被保留的那个标签
  if (!tagsStore.visitedViews.some((view) => view.path === route.path)) {
    router.push(target.path)
  }
  closeContextMenu()
}

function handleCloseAll(): void {
  const target = tagsStore.closeAll()
  if (target && target === route.path) {
    refreshTag({ path: target })
  } else if (target) {
    router.push(target)
  }
  closeContextMenu()
}

/* ---------------- 横向滚动 ---------------- */
const tagsWrapperRef = ref<HTMLElement | null>(null)

function getScrollWrap(): HTMLElement | null {
  const wrap = tagsWrapperRef.value
    ?.closest('.el-scrollbar')
    ?.querySelector('.el-scrollbar__wrap')
  return wrap instanceof HTMLElement ? wrap : null
}

function handleWheel(event: WheelEvent): void {
  const wrap = getScrollWrap()
  if (!wrap) return
  const delta = event.deltaY + (event.deltaX || 0)
  if (!delta) return
  const max = wrap.scrollWidth - wrap.clientWidth
  if (max <= 0) return
  const next = wrap.scrollLeft + delta
  if (next <= 0 || next >= max) return
  wrap.scrollLeft = next
  event.preventDefault()
}

function scrollToActiveTag(): void {
  const wrap = getScrollWrap()
  const activeEl = tagsWrapperRef.value?.querySelector('.tag-item.active')
  if (!wrap || !(activeEl instanceof HTMLElement)) return
  const wrapRect = wrap.getBoundingClientRect()
  const elRect = activeEl.getBoundingClientRect()
  if (elRect.left < wrapRect.left || elRect.right > wrapRect.right) {
    const target =
      wrap.scrollLeft + (elRect.left - wrapRect.left) - (wrapRect.width - activeEl.offsetWidth) / 2
    wrap.scrollTo({ left: Math.max(0, target), behavior: 'smooth' })
  }
}

watch(
  () => route.path,
  () => {
    addTag()
    closeContextMenu()
    nextTick(() => scrollToActiveTag())
  },
)
watch(
  () => tagsStore.visitedViews.length,
  () => nextTick(() => scrollToActiveTag()),
)

onMounted(() => {
  tagsStore.init(resolveMeta)
  addTag()
  document.addEventListener('click', handleClickOutside)
  nextTick(() => scrollToActiveTag())
})

onBeforeUnmount(() => {
  document.removeEventListener('click', handleClickOutside)
})
</script>

<template>
  <div class="tags-view">
    <el-scrollbar class="tags-scrollbar" @wheel="handleWheel">
      <div ref="tagsWrapperRef" class="tags-wrapper">
        <div
          v-for="tag in tagsStore.visitedViews"
          :key="tag.path"
          class="tag-item"
          :class="{ active: isActive(tag.path), 'flash-pop': flashingPath === tag.path }"
          @click="handleTagClick(tag)"
          @contextmenu.prevent="openContextMenu($event, tag)"
          @auxclick="onMiddleClick(tag, $event)"
        >
          <el-icon v-if="iconOf(tag)" :size="12"><component :is="iconOf(tag)" /></el-icon>
          <span class="tag-title">{{ resolveTitle(tag) }}</span>
          <button
            v-if="!tagsStore.isAffix(tag)"
            type="button"
            class="tag-close"
            :aria-label="t('common.close')"
            @click.stop="handleClose(tag)"
          >
            <el-icon><Close /></el-icon>
          </button>
        </div>
      </div>
    </el-scrollbar>

    <Teleport to="body">
      <ul
        v-show="contextMenuVisible"
        class="tags-context-menu"
        :style="{ left: `${contextMenuLeft}px`, top: `${contextMenuTop}px` }"
        @click="closeContextMenu"
      >
        <li @click="handleRefresh">
          <el-icon><Refresh /></el-icon>{{ t('tags.refresh') }}
        </li>
        <li :class="{ disabled: tagsStore.isAffix(selectedTag) }" @click="handleCloseCurrent">
          <el-icon><Close /></el-icon>{{ t('tags.closeCurrent') }}
        </li>
        <li @click="handleCloseOthers">
          <el-icon><CircleClose /></el-icon>{{ t('tags.closeOthers') }}
        </li>
        <li @click="handleCloseAll">
          <el-icon><Remove /></el-icon>{{ t('tags.closeAll') }}
        </li>
      </ul>
    </Teleport>
  </div>
</template>

<style scoped>
.tags-view {
  flex-shrink: 0;
  background: var(--app-card-bg);
  border-bottom: 1px solid var(--app-border);
}

.tags-scrollbar {
  height: 32px;
  white-space: nowrap;
}

.tags-wrapper {
  display: inline-flex;
  align-items: center;
  height: 32px;
  padding: 0 8px;
  gap: 4px;
}

.tag-item {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 22px;
  padding: 0 8px;
  font-size: var(--app-font-xs);
  color: var(--app-text-secondary);
  background: var(--app-card-bg);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius-sm);
  cursor: pointer;
  white-space: nowrap;
}

.tag-item:hover {
  color: var(--app-primary);
  border-color: var(--app-primary);
}

.tag-item.active {
  color: var(--app-text-on-primary);
  background: var(--app-primary);
  border-color: var(--app-primary);
}

.tag-item.flash-pop {
  animation: tag-flash 1.4s ease;
}

@keyframes tag-flash {
  0%,
  100% {
    opacity: 1;
  }
  50% {
    opacity: 0.35;
  }
}

.tag-close {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  padding: 1px;
  border: 0;
  background: none;
  color: inherit;
  font: inherit;
  font-size: var(--app-font-xs);
  border-radius: 50%;
  cursor: pointer;
  transition: background var(--app-transition-fast), color var(--app-transition-fast);
}

/* 关闭按钮 hover：语义色底 + 反白图标。
   普通标签是浅色底，激活标签是主色底，两种情况下红底白图标都清晰，
   暗色模式下同样保持高对比。 */
.tag-close:hover {
  background: var(--app-danger);
  color: var(--app-text-on-primary);
}
</style>

<style>
.tags-context-menu {
  position: fixed;
  z-index: var(--app-z-context-menu);
  min-width: 150px;
  margin: 0;
  padding: 4px;
  list-style: none;
  background: var(--app-card-bg);
  border: 1px solid var(--app-border);
  border-radius: var(--app-radius-md);
  box-shadow: var(--app-shadow-md);
}

.tags-context-menu li {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 7px 12px;
  font-size: var(--app-font-sm);
  color: var(--app-text-secondary);
  cursor: pointer;
  border-radius: var(--app-radius-sm);
}

.tags-context-menu li:hover {
  background: var(--app-hover-bg);
  color: var(--app-primary);
}

.tags-context-menu li.disabled {
  color: var(--app-text-muted);
  cursor: not-allowed;
}
</style>
