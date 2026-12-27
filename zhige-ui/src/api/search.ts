import { getAccessToken, http } from '@/api/http'
import type { SearchResult } from '@/types/search'

/** 全站全文检索（GET /api/search，访客仅限公开已发布，站长可搜全部已发布） */
export async function searchNotes(
  q: string,
  page = 1,
  size = 10,
): Promise<SearchResult> {
  return http.get<SearchResult>('/search', {
    params: { q: q.trim(), page, size },
    skipAuthRefresh: !getAccessToken(),
  })
}
