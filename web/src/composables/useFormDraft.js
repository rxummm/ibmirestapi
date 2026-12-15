import { computed, onBeforeUnmount, watch } from 'vue'
import { formDraftKey } from '../constants/storageKeys'
import { readJson, removeKey, writeJson } from '../utils/storage'

const DRAFT_DEBOUNCE_MS = 300

/**
 * 表单草稿：把未提交的内容按 scope 写入 localStorage，再次打开同一表单时恢复。
 *
 * scope 可以是字符串或 getter，例如 `menus:create`、`clients:edit:web-console`；
 * enabled 用于只在对话框打开期间保存，避免关闭时把重置后的空表单写回草稿。
 *
 * @param {{ form: object, scope: string | (() => string),
 *           enabled?: boolean | (() => boolean) }} options
 */
export function useFormDraft({ form, scope, enabled = true }) {
  const storageKey = computed(() => {
    const value = typeof scope === 'function' ? scope() : scope
    return value ? formDraftKey(value) : ''
  })
  const isEnabled = typeof enabled === 'function' ? enabled : () => Boolean(enabled)

  let timer = null
  let pending = null

  function cancelTimer() {
    if (timer) {
      clearTimeout(timer)
      timer = null
    }
  }

  function flush() {
    if (pending) writeJson(pending.key, pending.value)
    pending = null
    cancelTimer()
  }

  watch(
    () => ({ ...form }),
    (value) => {
      if (!isEnabled() || !storageKey.value) return
      cancelTimer()
      // 捕获当前键与值：延迟写入期间切换表单也不会写错位置。
      pending = { key: storageKey.value, value }
      timer = setTimeout(flush, DRAFT_DEBOUNCE_MS)
    },
    { deep: true },
  )

  /** 把已保存的草稿合并进表单；返回是否恢复成功。 */
  function restore() {
    if (!storageKey.value) return false
    const draft = readJson(storageKey.value, null)
    if (!draft || typeof draft !== 'object' || Array.isArray(draft)) return false
    Object.assign(form, draft)
    return true
  }

  /** 提交成功后清除当前草稿。 */
  function clear() {
    pending = null
    cancelTimer()
    if (storageKey.value) removeKey(storageKey.value)
  }

  // 组件销毁前把最后一次输入落盘，避免防抖窗口内的内容丢失。
  onBeforeUnmount(flush)

  return { restore, clear, storageKey }
}
