import { ref } from 'vue'

export interface TablePageInitial {
  page?: number
  size?: number
  total?: number
}

/**
 * 列表分页状态：page / size / total / loading。
 *
 * 页码统一 0 起，可直接与 AppPagination、后端 page 参数对接。
 */
export function useTablePage(initial: TablePageInitial = {}) {
  const page = ref<number>(initial.page ?? 0)
  const size = ref<number>(initial.size ?? 20)
  const total = ref<number>(initial.total ?? 0)
  const loading = ref<boolean>(false)

  /** 分页组件回传 0 起页码 */
  function handlePageChange(value: unknown): void {
    page.value = Math.max(0, Number(value) || 0)
  }

  /** 每页条数变化后回到第一页，避免停留在越界页码 */
  function handleSizeChange(value: unknown): void {
    const next = Number(value)
    if (next > 0) size.value = next
    page.value = 0
  }

  /** 筛选条件变化时重置到第一页 */
  function resetPage(): void {
    page.value = 0
  }

  return {
    page,
    size,
    total,
    loading,
    handlePageChange,
    handleSizeChange,
    resetPage,
  }
}
