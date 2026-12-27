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

/** 格式化相对时间（用于搜索结果、首页文章列表） */
export function formatRelativeTime(value?: string | null): string {
  if (!value) return '—'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return value

  const diffSeconds = Math.floor((Date.now() - date.getTime()) / 1000)
  if (diffSeconds < 60) return '刚刚'
  const diffMinutes = Math.floor(diffSeconds / 60)
  if (diffMinutes < 60) return `${diffMinutes} 分钟前`
  const diffHours = Math.floor(diffMinutes / 60)
  if (diffHours < 24) return `${diffHours} 小时前`
  const diffDays = Math.floor(diffHours / 24)
  if (diffDays < 30) return `${diffDays} 天前`
  return formatDate(value)
}

/** 格式化字数（如 1,240 字） */
export function formatWordCount(count?: number | null): string {
  const num = Number(count ?? 0)
  if (!Number.isFinite(num) || num <= 0) return '0 字'
  return `${num.toLocaleString('zh-CN')} 字`
}

/** 估算阅读时长（按 350 字/分钟） */
export function estimateReadMinutes(wordCount?: number | null): number {
  const num = Number(wordCount ?? 0)
  if (!Number.isFinite(num) || num <= 0) return 1
  return Math.max(1, Math.ceil(num / 350))
}

/** 计算距离到期日剩余天数 */
export function getRemainingDays(expiresAt?: string | null): number {
  if (!expiresAt) return 0
  const target = new Date(expiresAt).getTime()
  if (Number.isNaN(target)) return 0
  const diffMs = target - Date.now()
  return Math.max(0, Math.ceil(diffMs / (1000 * 60 * 60 * 24)))
}

/** 提取头像占位首字符 */
export function getAvatarInitial(name?: string | null): string {
  const trimmed = name?.trim()
  if (!trimmed) return '阁'
  return trimmed.slice(0, 1).toUpperCase()
}

/** 校验站内安全跳转路径，避免开放重定向 */
export function resolveSafeRedirect(raw: unknown, fallback = '/notes'): string {
  if (typeof raw !== 'string') return fallback
  const trimmed = raw.trim()
  if (!trimmed.startsWith('/') || trimmed.startsWith('//')) return fallback
  if (trimmed.startsWith('/login')) return fallback
  return trimmed
}

/** 校验外链协议安全性（仅放行 http / https） */
export function isSafeExternalUrl(url?: string | null): boolean {
  if (!url) return false
  return /^https?:\/\//i.test(url.trim())
}
