<script setup lang="ts">
/**
 * 加载占位：loading 时显示 el-skeleton，加载完成后渲染默认插槽。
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
  <el-skeleton v-if="loading" :rows="rows" animated />
  <slot v-else />
</template>
