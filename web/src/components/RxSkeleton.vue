<script setup lang="ts">
/**
 * 加载占位：loading 时显示 el-skeleton，加载完成后渲染默认插槽。
 * 骨架与真实内容之间用淡入淡出切换（mode="out-in"），减少动效时由全局媒体查询兜底。
 */
interface Props {
  /** 骨架行数 */
  rows?: number
  /** 是否处于加载中 */
  loading?: boolean
}

withDefaults(defineProps<Props>(), {
  rows: 3,
  loading: true,
})
</script>

<template>
  <Transition name="fade" mode="out-in">
    <el-skeleton v-if="loading" key="skeleton" :rows="rows" animated />
    <div v-else key="content" class="rx-skeleton__content">
      <slot />
    </div>
  </Transition>
</template>

<style scoped>
.rx-skeleton__content {
  min-width: 0;
}

.fade-enter-active,
.fade-leave-active {
  transition: opacity var(--app-transition-base);
}

.fade-enter-from,
.fade-leave-to {
  opacity: 0;
}
</style>
