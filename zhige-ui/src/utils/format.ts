/** 将 ISO / 时间字符串格式化为 YYYY-MM-DD */
export function formatDate(value?: string | null): string {
  if (!value) return '—'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return value
  const year = date.getFullYear()
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}

/** 将 ISO / 时间字符串格式化为 YYYY-MM-DD HH:mm */
export function formatDateTime(value?: string | null): string {
  if (!value) return '—'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return value
  const hours = String(date.getHours()).padStart(2, '0')
  const minutes = String(date.getMinutes()).padStart(2, '0')
  return `${formatDate(value)} ${hours}:${minutes}`
}

/** 提取头像占位首字符 */
export function getAvatarInitial(name?: string | null): string {
  const trimmed = name?.trim()
  if (!trimmed) return '阁'
  return trimmed.slice(0, 1).toUpperCase()
}

/** 校验站内安全跳转路径，避免开放重定向 */
export function resolveSafeRedirect(raw: unknown, fallback = '/workspace'): string {
  if (typeof raw !== 'string') return fallback
  const trimmed = raw.trim()
  if (!trimmed.startsWith('/') || trimmed.startsWith('//')) return fallback
  if (trimmed.startsWith('/login') || trimmed.startsWith('/register')) return fallback
  return trimmed
}
