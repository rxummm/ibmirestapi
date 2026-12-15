import { ElMessageBox } from 'element-plus'
import { i18n } from '../i18n'

/**
 * 通用危险操作确认框（删除 / 禁用 / 撤销等）。
 *
 * @param {string} message 提示正文，调用方传入已翻译的文案
 * @param {string} [title] 标题，缺省使用 common.confirmTitle
 * @returns {Promise<boolean>} 点击确认返回 true；取消或关闭返回 false
 */
export async function confirmDelete(message, title) {
  const t = i18n.global.t
  try {
    await ElMessageBox.confirm(message, title || t('common.confirmTitle'), {
      confirmButtonText: t('common.confirm'),
      cancelButtonText: t('common.cancel'),
      type: 'warning',
    })
    return true
  } catch {
    return false
  }
}
