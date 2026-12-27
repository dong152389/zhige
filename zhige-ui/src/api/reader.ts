import { http } from '@/api/http'
import type {
  PublicBookReader,
  PublicDocDetail,
  VerifyBookPasswordResult,
} from '@/types/reader'

/** 获取阅读端知识库元信息与可见目录树（GET /api/public/books/{username}/{bookSlug}） */
export async function getPublicBook(
  username: string,
  bookSlug: string,
  bookAccessToken?: string,
): Promise<PublicBookReader> {
  const path = `/public/books/${encodeURIComponent(username)}/${encodeURIComponent(bookSlug)}`
  return http.get<PublicBookReader>(path, bookAccessToken ? { bookAccessToken } : undefined)
}

/** 校验加密知识库访问密码并签发短期访问令牌（POST /api/public/books/{username}/{bookSlug}/verify-password） */
export async function verifyBookPassword(
  username: string,
  bookSlug: string,
  password: string,
): Promise<VerifyBookPasswordResult> {
  const path = `/public/books/${encodeURIComponent(username)}/${encodeURIComponent(bookSlug)}/verify-password`
  return http.post<VerifyBookPasswordResult, { password: string }>(
    path,
    { password },
    { skipAuth: true, skipAuthRefresh: true },
  )
}

/** 获取阅读端已发布文档正文、大纲与上下篇导航（GET /api/public/books/{username}/{bookSlug}/docs/{docSlug}） */
export async function getPublicDoc(
  username: string,
  bookSlug: string,
  docSlug: string,
  bookAccessToken?: string,
): Promise<PublicDocDetail> {
  const path = `/public/books/${encodeURIComponent(username)}/${encodeURIComponent(bookSlug)}/docs/${encodeURIComponent(docSlug)}`
  return http.get<PublicDocDetail>(path, bookAccessToken ? { bookAccessToken } : undefined)
}
