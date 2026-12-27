import {
  clearBookAccessToken,
  getBookAccessToken,
  setBookAccessToken,
} from '@/api/http'

/** 构造加密知识库访问令牌的 sessionStorage 逻辑键（对应 zhige-book-token:${username}/${bookSlug}） */
export function buildBookTokenKey(username: string, bookSlug: string): string {
  return `${username.trim()}/${bookSlug.trim()}`
}

/** 读取当前会话缓存的加密知识库访问令牌 */
export function readBookToken(username: string, bookSlug: string): string | null {
  try {
    return getBookAccessToken(buildBookTokenKey(username, bookSlug))
  } catch {
    return null
  }
}

/** 保存加密知识库访问令牌到 sessionStorage（刷新保留，关闭标签页自动清理） */
export function saveBookToken(username: string, bookSlug: string, token: string): void {
  try {
    setBookAccessToken(buildBookTokenKey(username, bookSlug), token)
  } catch {
    // 忽略隐私模式或存储受限异常
  }
}

/** 清理失效的加密知识库访问令牌 */
export function removeBookToken(username: string, bookSlug: string): void {
  try {
    clearBookAccessToken(buildBookTokenKey(username, bookSlug))
  } catch {
    // 忽略隐私模式或存储受限异常
  }
}
