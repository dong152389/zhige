import { getAccessToken, http } from '@/api/http'
import type { PageResult } from '@/types/api'
import type { PlazaBook, PlazaBookQuery } from '@/types/plaza'

/** 分页查询发现广场公开知识库（GET /api/plaza/books） */
export async function listPlazaBooks(
  params: PlazaBookQuery = {},
): Promise<PageResult<PlazaBook>> {
  const query: Record<string, string | number> = {}
  if (params.page !== undefined) query.page = params.page
  if (params.size !== undefined) query.size = params.size
  if (params.category && params.category.trim()) {
    query.category = params.category.trim()
  }
  if (params.sort) {
    query.sort = params.sort
  }
  if (params.keyword && params.keyword.trim()) {
    query.keyword = params.keyword.trim()
  }

  return http.get<PageResult<PlazaBook>>('/plaza/books', {
    params: query,
    skipAuthRefresh: !getAccessToken(),
  })
}
