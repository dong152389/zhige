/**
 * 将 ISO / 时间字符串格式化为 `YYYY-MM-DD`。
 *
 * @param value 待格式化的时间字符串
 * @returns 格式化日期字符串，空值返回 `'—'`
 */
export function formatDate(value?: string | null): string {
  if (!value) return '—'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return value
  const year = date.getFullYear()
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}

/**
 * 将 ISO / 时间字符串格式化为 `YYYY-MM-DD HH:mm`。
 *
 * @param value 待格式化的时间字符串
 * @returns 格式化日期时间字符串，空值返回 `'—'`
 */
export function formatDateTime(value?: string | null): string {
  if (!value) return '—'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return value
  const hours = String(date.getHours()).padStart(2, '0')
  const minutes = String(date.getMinutes()).padStart(2, '0')
  return `${formatDate(value)} ${hours}:${minutes}`
}

/**
 * 将 ISO / 时间字符串格式化为 `HH:mm`。
 *
 * @param value 待格式化的时间字符串
 * @returns 格式化时分字符串，空值返回 `'—'`
 */
export function formatTimeOnly(value?: string | null): string {
  if (!value) return '—'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return value
  const hours = String(date.getHours()).padStart(2, '0')
  const minutes = String(date.getMinutes()).padStart(2, '0')
  return `${hours}:${minutes}`
}

/**
 * 计算时间轴按天分组的稳定键值与中文日期分组标题（如「今天」「昨天」「12月28日」「2025年10月18日」）。
 *
 * @param value 待分组的时间字符串
 * @returns 包含稳定日期键 `key` 与中文展示标签 `label` 的对象
 */
export function formatTimelineDayLabel(value?: string | null): { key: string; label: string } {
  if (!value) return { key: 'unknown', label: '未知日期' }
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) {
    return { key: value, label: value }
  }

  const key = formatDate(value)
  const now = new Date()
  const todayStart = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime()
  const targetStart = new Date(date.getFullYear(), date.getMonth(), date.getDate()).getTime()
  const diffDays = Math.round((todayStart - targetStart) / (1000 * 60 * 60 * 24))

  if (diffDays === 0) return { key, label: '今天' }
  if (diffDays === 1) return { key, label: '昨天' }

  const month = date.getMonth() + 1
  const day = date.getDate()
  if (date.getFullYear() === now.getFullYear()) {
    return { key, label: `${month}月${day}日` }
  }
  return { key, label: `${date.getFullYear()}年${month}月${day}日` }
}

/**
 * 将历史快照时间格式化为自然中文时间戳（如「今天 15:20」「昨天 20:05」「12月28日 14:30」）。
 *
 * @param value 快照创建时间字符串
 * @returns 适合弹窗与标题栏展示的人性化快照时间戳
 */
export function formatSnapshotTimestamp(value?: string | null): string {
  if (!value) return '—'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return value
  const { label } = formatTimelineDayLabel(value)
  return `${label} ${formatTimeOnly(value)}`
}

/**
 * 格式化相对时间（用于搜索结果、首页文章列表）。
 *
 * @param value 待格式化的时间字符串
 * @returns 中文相对时间文案或 `YYYY-MM-DD` 日期
 */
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

/**
 * 格式化字数（如 `1,240 字`）。
 *
 * @param count 原始字数
 * @returns 带千分位分隔符的中文数字文案
 */
export function formatWordCount(count?: number | null): string {
  const num = Number(count ?? 0)
  if (!Number.isFinite(num) || num <= 0) return '0 字'
  return `${num.toLocaleString('zh-CN')} 字`
}

/**
 * 估算阅读时长（按 350 字/分钟向上取整，至少 1 分钟）。
 *
 * @param wordCount 文章字数
 * @returns 预计阅读分钟数
 */
export function estimateReadMinutes(wordCount?: number | null): number {
  const num = Number(wordCount ?? 0)
  if (!Number.isFinite(num) || num <= 0) return 1
  return Math.max(1, Math.ceil(num / 350))
}

/**
 * 计算距离到期日剩余天数（向下保底为 0）。
 *
 * @param expiresAt 到期时间字符串
 * @returns 剩余天数整数
 */
export function getRemainingDays(expiresAt?: string | null): number {
  if (!expiresAt) return 0
  const target = new Date(expiresAt).getTime()
  if (Number.isNaN(target)) return 0
  const diffMs = target - Date.now()
  return Math.max(0, Math.ceil(diffMs / (1000 * 60 * 60 * 24)))
}

/**
 * 提取头像占位首字符（为空时兜底返回 `'阁'`）。
 *
 * @param name 昵称或站点名称
 * @returns 大写首字符
 */
export function getAvatarInitial(name?: string | null): string {
  const trimmed = name?.trim()
  if (!trimmed) return '阁'
  return trimmed.slice(0, 1).toUpperCase()
}

/**
 * 校验站内安全跳转路径，避免开放重定向漏洞。
 *
 * @param raw 待校验的原始跳转参数
 * @param fallback 校验不通过时的默认跳转路径
 * @returns 安全的站内相对路径
 */
export function resolveSafeRedirect(raw: unknown, fallback = '/notes'): string {
  if (typeof raw !== 'string') return fallback
  const trimmed = raw.trim()
  if (!trimmed.startsWith('/') || trimmed.startsWith('//')) return fallback
  if (trimmed.startsWith('/login')) return fallback
  return trimmed
}

/**
 * 校验外链协议安全性（仅放行 http / https）。
 *
 * @param url 待校验的 URL 字符串
 * @returns 若为安全的 HTTP/HTTPS 链接则返回 true
 */
export function isSafeExternalUrl(url?: string | null): boolean {
  if (!url) return false
  return /^https?:\/\//i.test(url.trim())
}
