import type { NoteVisibility } from '@/types/note'

/** 单条全文检索命中项 */
export interface SearchHit {
  docId: string
  slug: string
  title: string
  snippet: string
  visibility: NoteVisibility
  updatedAt: string
}

/** 全文检索分页响应（GET /api/search） */
export interface SearchResult {
  query: string
  total: number
  page: number
  size: number
  hits: SearchHit[]
}
