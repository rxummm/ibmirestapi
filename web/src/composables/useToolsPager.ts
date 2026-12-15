import { ref } from 'vue'

/**
 * 数据浏览 / 通用查询共用的分页状态。
 *
 * 页码统一 0 起，可直接与 AppPagination 和后端 page 参数对接。
 * 切换服务器、库、表时调用 reset()，确保回到第一页。
 */
export function useToolsPager(initialSize = 20) {
  const page = ref<number>(0)
  const size = ref<number>(initialSize)

  function reset(): void {
    page.value = 0
  }

  function setPage(value: unknown): void {
    page.value = Math.max(0, Number(value) || 0)
  }

  function setSize(value: unknown): void {
    const next = Number(value)
    if (next > 0) size.value = next
    // 每页条数变化后回到第一页，避免停留在越界页码
    reset()
  }

  return { page, size, reset, setPage, setSize }
}
