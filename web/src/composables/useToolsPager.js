import { ref } from 'vue'

/**
 * 数据浏览 / 通用查询共用的分页状态。
 *
 * 页码统一 0 起，可直接与 AppPagination 和后端 page 参数对接。
 * 切换服务器、库、表时调用 reset()，确保回到第一页。
 */
export function useToolsPager(initialSize = 20) {
  const page = ref(0)
  const size = ref(initialSize)

  function reset() {
    page.value = 0
  }

  function setPage(value) {
    page.value = Math.max(0, Number(value) || 0)
  }

  function setSize(value) {
    const next = Number(value)
    if (next > 0) size.value = next
    // 每页条数变化后回到第一页，避免停留在越界页码
    reset()
  }

  return { page, size, reset, setPage, setSize }
}
