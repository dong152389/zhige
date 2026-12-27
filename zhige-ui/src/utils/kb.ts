import { formatDate } from '@/utils/format'

/** 知识库路径标识（slug）规则：2-64 位字母、数字、下划线或连字符 */
export const BOOK_SLUG_REGEX = /^[a-zA-Z0-9_-]{2,64}$/

/** 文档节点路径标识（slug）规则：2-64 位字母、数字、下划线或连字符 */
export const NODE_SLUG_REGEX = /^[a-zA-Z0-9_-]{2,64}$/

/** 校验绝对 HTTP/HTTPS URL（用于外链跳转，防止 javascript: 协议注入） */
export function isSafeHttpUrl(raw?: string | null): boolean {
  if (!raw) return false
  const trimmed = raw.trim()
  if (!trimmed) return false
  try {
    const parsed = new URL(trimmed)
    return parsed.protocol === 'http:' || parsed.protocol === 'https:'
  } catch {
    return false
  }
}

/** 校验媒体/封面地址（允许 https://、http:// 或站内单斜杠路径） */
export function isSafeMediaUrl(raw?: string | null): boolean {
  if (!raw) return false
  const trimmed = raw.trim()
  if (!trimmed) return false
  if (trimmed.startsWith('/') && !trimmed.startsWith('//')) {
    return true
  }
  return isSafeHttpUrl(trimmed)
}

/** 提取 URL 主机名用于外链简短展示 */
export function getUrlHostname(raw?: string | null): string {
  if (!raw) return ''
  try {
    return new URL(raw).hostname.replace(/^www\./, '')
  } catch {
    return ''
  }
}

/** 将 ISO 时间格式化为友好的相对时间文本 */
export function formatRelativeTime(value?: string | null): string {
  if (!value) return '—'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return value

  const diffMs = Date.now() - date.getTime()
  if (diffMs < 0) return formatDate(value)

  const diffMinutes = Math.floor(diffMs / 60_000)
  if (diffMinutes < 1) return '刚刚'
  if (diffMinutes < 60) return `${diffMinutes} 分钟前`

  const diffHours = Math.floor(diffMinutes / 60)
  if (diffHours < 24) return `${diffHours} 小时前`

  const diffDays = Math.floor(diffHours / 24)
  if (diffDays < 30) return `${diffDays} 天前`

  return formatDate(value)
}

/** 紧凑数字展示（如 1.2k） */
export function formatCompactCount(count?: number | null): string {
  const num = Number(count ?? 0)
  if (!Number.isFinite(num) || num <= 0) return '0'
  if (num < 1000) return String(num)
  if (num < 10_000) return `${(num / 1000).toFixed(1).replace(/\.0$/, '')}k`
  return `${(num / 10_000).toFixed(1).replace(/\.0$/, '')}w`
}
