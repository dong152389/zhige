import { http } from '@/api/http'
import type {
  CreateBookPayload,
  InteractionStatus,
  KbBook,
  UpdateBookPayload,
} from '@/types/kb'

/** 获取我的知识库列表（GET /api/books） */
export async function listMyBooks(): Promise<KbBook[]> {
  return http.get<KbBook[]>('/books')
}

/** 获取我收藏的知识库列表（GET /api/books/starred） */
export async function listStarredBooks(): Promise<KbBook[]> {
  return http.get<KbBook[]>('/books/starred')
}

/** 新建知识库（POST /api/books） */
export async function createBook(payload: CreateBookPayload): Promise<KbBook> {
  return http.post<KbBook, CreateBookPayload>('/books', payload)
}

/** 获取知识库详情与设置（GET /api/books/{bookId}） */
export async function getBook(bookId: string): Promise<KbBook> {
  return http.get<KbBook>(`/books/${encodeURIComponent(bookId)}`)
}

/** 更新知识库设置（PUT /api/books/{bookId}） */
export async function updateBook(bookId: string, payload: UpdateBookPayload): Promise<KbBook> {
  return http.put<KbBook, UpdateBookPayload>(`/books/${encodeURIComponent(bookId)}`, payload)
}

/** 删除知识库并移入回收站（DELETE /api/books/{bookId}） */
export async function deleteBook(bookId: string): Promise<void> {
  await http.delete<unknown>(`/books/${encodeURIComponent(bookId)}`)
}

/** 点赞 / 取消点赞知识库（POST /api/books/{bookId}/like） */
export async function toggleLikeBook(
  bookId: string,
  bookAccessToken?: string,
): Promise<InteractionStatus> {
  return http.post<InteractionStatus>(
    `/books/${encodeURIComponent(bookId)}/like`,
    undefined,
    bookAccessToken ? { bookAccessToken } : undefined,
  )
}

/** 收藏 / 取消收藏知识库（POST /api/books/{bookId}/star） */
export async function toggleStarBook(
  bookId: string,
  bookAccessToken?: string,
): Promise<InteractionStatus> {
  return http.post<InteractionStatus>(
    `/books/${encodeURIComponent(bookId)}/star`,
    undefined,
    bookAccessToken ? { bookAccessToken } : undefined,
  )
}
