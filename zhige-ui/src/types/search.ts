/** 单条全文检索命中项 */
export interface SearchHit {
  docId: string
  bookId: string
  ownerUsername: string
  bookSlug: string
  bookName: string
  docSlug: string
  title: string
  snippet: string
  updatedAt: string
}

/** 全文检索分页响应（对应 /api/search/plaza 与 /api/search/books/{bookId}） */
export interface SearchResult {
  query: string
  total: number
  page: number
  size: number
  hits: SearchHit[]
}
