import { getAccessToken, http } from '@/api/http'
import type { SearchResult } from '@/types/search'

/**
 * 全站全文检索（GET /api/search，访客仅限公开已发布，站长可搜全部已发布）
 *
 * @param q 搜索关键词
 * @param page 页码（从 1 开始，默认 1）
 * @param size 每页条数（默认 10）
 * @returns 检索分页结果与命中高亮摘要
 */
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
