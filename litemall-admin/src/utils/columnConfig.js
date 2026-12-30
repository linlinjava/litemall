// 列表页列显示/隐藏与搜索栏显示状态的本地配置
// 配置按 columnKey 区分页面，保存在浏览器 localStorage 中，仅作用于当前浏览器；
// 存储不可用（隐私模式、配额已满）时静默降级，不影响页面列显隐的即时切换。

const STORAGE_PREFIX = 'litemall.column-config.'

export function columnStorageKey(columnKey) {
  return STORAGE_PREFIX + columnKey
}

export function loadColumnConfig(columnKey) {
  if (!columnKey) {
    return null
  }
  try {
    if (typeof window === 'undefined' || !window.localStorage) {
      return null
    }
    const raw = window.localStorage.getItem(columnStorageKey(columnKey))
    if (!raw) {
      return null
    }
    const parsed = JSON.parse(raw)
    if (!parsed || typeof parsed !== 'object') {
      return null
    }
    return {
      search: parsed.search !== false,
      hidden: Array.isArray(parsed.hidden)
        ? parsed.hidden.filter(key => typeof key === 'string')
        : []
    }
  } catch (e) {
    return null
  }
}

export function saveColumnConfig(columnKey, config) {
  if (!columnKey) {
    return
  }
  try {
    if (typeof window === 'undefined' || !window.localStorage) {
      return
    }
    const value = {
      search: !config || config.search !== false,
      hidden: config && Array.isArray(config.hidden)
        ? config.hidden.filter(key => typeof key === 'string')
        : []
    }
    window.localStorage.setItem(columnStorageKey(columnKey), JSON.stringify(value))
  } catch (e) {
    // 存储异常时忽略，避免影响列显隐操作
  }
}

export function normalizeHiddenKeys(columns, hidden) {
  const list = columns || []
  const keys = list.map(col => col.key)
  return (hidden || []).filter(key => keys.indexOf(key) >= 0)
}

export function applyHiddenColumns(columns, hidden) {
  const normalized = normalizeHiddenKeys(columns, hidden)
  const list = columns || []
  list.forEach(col => {
    col.visible = normalized.indexOf(col.key) === -1
  })
  return normalized
}
