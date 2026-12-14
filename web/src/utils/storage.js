/**
 * localStorage 读写封装：浏览器禁用存储 / 配额已满 / 内容被手动改坏时都不抛异常。
 * 所有模块统一走这里，避免各处 try/catch 行为不一致。
 */
export function readString(key, fallback = null) {
  try {
    const value = localStorage.getItem(key)
    return value === null ? fallback : value
  } catch (_) {
    return fallback
  }
}

export function writeString(key, value) {
  try {
    localStorage.setItem(key, value)
  } catch (_) {
    // 存储不可用时静默降级为「不持久化」，不影响页面功能
  }
}

export function readJson(key, fallback) {
  try {
    const raw = localStorage.getItem(key)
    return raw === null ? fallback : JSON.parse(raw)
  } catch (_) {
    return fallback
  }
}

export function writeJson(key, value) {
  try {
    localStorage.setItem(key, JSON.stringify(value))
  } catch (_) {
    // 同上：无法持久化时忽略
  }
}

export function removeKey(key) {
  try {
    localStorage.removeItem(key)
  } catch (_) {
    // 同上：存储不可用时忽略
  }
}
