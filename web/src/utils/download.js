/**
 * 文件下载工具：解析 Content-Disposition 文件名并触发浏览器下载。
 */

/**
 * 从 Content-Disposition 响应头解析文件名。
 * 优先使用 RFC 5987 的 filename*（可携带非 ASCII 字符），回退到普通 filename。
 * @param {string} header
 * @param {string} fallback
 * @returns {string}
 */
export function filenameFromContentDisposition(header, fallback = '') {
  if (!header) return fallback

  const encoded = /filename\*\s*=\s*(?:UTF-8'')?([^;]+)/i.exec(header)
  if (encoded?.[1]) {
    const value = encoded[1].trim().replace(/^"|"$/g, '')
    try {
      return decodeURIComponent(value)
    } catch {
      return value || fallback
    }
  }

  const plain = /filename\s*=\s*"?([^";]+)"?/i.exec(header)
  return plain?.[1]?.trim() || fallback
}

/**
 * 触发浏览器下载一个 Blob。
 * @param {Blob} blob
 * @param {string} filename
 */
export function downloadBlob(blob, filename = 'download') {
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  link.style.display = 'none'
  document.body.appendChild(link)
  link.click()
  link.remove()
  // 等浏览器开始下载后再释放对象 URL
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}
