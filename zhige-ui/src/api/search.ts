import { getAccessToken, http } from '@/api/http'
import type { SearchResult } from '@/types/search'

/** 发现广场公开文档全文检索（GET /api/search/plaza） */
export async function searchPlaza(
  q: string,
  page = 1,
  size = 10,
): Promise<SearchResult> {
  return http.get<SearchResult>('/search/plaza', {
    params: { q: q.trim(), page, size },
    skipAuthRefresh: !getAccessToken(),
  })
}

/** 知识库内全文检索（GET /api/search/books/{bookId}，支持携带加密库访问令牌） */
export async function searchBook(
  bookId: string,
  q: string,
  bookAccessToken?: string,
  page = 1,
  size = 10,
): Promise<SearchResult> {
  return http.get<SearchResult>(`/search/books/${encodeURIComponent(bookId)}`, {
    params: { q: q.trim(), page, size },
    ...(bookAccessToken ? { bookAccessToken } : {}),
    skipAuthRefresh: !getAccessToken(),
  })
}
