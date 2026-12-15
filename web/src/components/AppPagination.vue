<script setup>
/**
 * 通用分页组件。
 *
 * 对外统一使用 0 起页码（与后端 page 参数一致），
 * Element Plus 内部使用 1 起页码，这里集中做一次转换，页面无需关心。
 */
defineProps({
  /** 总条数 */
  total: { type: Number, default: 0 },
  /** 当前页，0 起 */
  page: { type: Number, default: 0 },
  /** 每页条数 */
  size: { type: Number, default: 20 },
  /** 可选的每页条数 */
  pageSizes: { type: Array, default: () => [10, 20, 50, 100] },
})

const emit = defineEmits(['update:page', 'update:size'])

/** el-pagination 回传 1 起页码，转换成 0 起后再抛给父组件 */
function handleCurrentChange(value) {
  emit('update:page', value - 1)
}

function handleSizeChange(value) {
  emit('update:size', value)
}
</script>

<template>
  <el-pagination
    v-if="total > 0"
    background
    layout="total, sizes, prev, pager, next"
    :current-page="page + 1"
    :page-size="size"
    :page-sizes="pageSizes"
    :total="total"
    @current-change="handleCurrentChange"
    @size-change="handleSizeChange"
  />
</template>
