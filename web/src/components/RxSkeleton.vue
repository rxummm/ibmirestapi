<script setup>
/**
 * 加载占位：loading 时显示 el-skeleton，加载完成后渲染默认插槽。
 */
defineProps({
  /** 骨架行数 */
  rows: { type: Number, default: 3 },
  /** 是否处于加载中 */
  loading: { type: Boolean, default: true },
})
</script>

<template>
  <el-skeleton v-if="loading" :rows="rows" animated />
  <slot v-else />
</template>
