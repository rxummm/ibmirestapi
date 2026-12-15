<script setup lang="ts">
/**
 * 通用分页组件。
 *
 * 对外统一使用 0 起页码（与后端 page 参数一致），
 * Element Plus 内部使用 1 起页码，这里集中做一次转换，页面无需关心。
 */
import { PAGE_SIZES } from '../constants/pagination'

interface Props {
  /** 总条数 */
  total?: number
  /** 当前页，0 起 */
  page?: number
  /** 每页条数 */
  size?: number
  /** 可选的每页条数 */
  pageSizes?: number[]
}

withDefaults(defineProps<Props>(), {
  total: 0,
  page: 0,
  size: 20,
  pageSizes: () => [...PAGE_SIZES],
})

const emit = defineEmits<{
  'update:page': [page: number]
  'update:size': [size: number]
}>()

/** el-pagination 回传 1 起页码，转换成 0 起后再抛给父组件 */
function handleCurrentChange(value: number) {
  emit('update:page', value - 1)
}

function handleSizeChange(value: number) {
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
