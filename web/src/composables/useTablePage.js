import { ref } from 'vue'

/**
 * 列表分页状态：page / size / total / loading。
 *
 * 页码统一 0 起，可直接与 AppPagination、后端 page 参数对接。
 *
 * @param {{ page?: number, size?: number, total?: number }} [initial] 初始值
 */
export function useTablePage(initial = {}) {
  const page = ref(initial.page ?? 0)
  const size = ref(initial.size ?? 20)
  const total = ref(initial.total ?? 0)
  const loading = ref(false)

  /** 分页组件回传 0 起页码 */
  function handlePageChange(value) {
    page.value = Math.max(0, Number(value) || 0)
  }

  /** 每页条数变化后回到第一页，避免停留在越界页码 */
  function handleSizeChange(value) {
    const next = Number(value)
    if (next > 0) size.value = next
    page.value = 0
  }

  /** 筛选条件变化时重置到第一页 */
  function resetPage() {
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
