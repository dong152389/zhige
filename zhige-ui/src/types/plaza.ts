import type { BookCategory } from '@/types/kb'

export type PlazaSort = 'featured' | 'hot' | 'latest'

/** 发现广场知识库卡片数据（对应 GET /api/plaza/books） */
export interface PlazaBook {
  id: string
  slug: string
  name: string
  description: string
  coverUrl: string
  category: BookCategory
  isFeatured: boolean
  likeCount: number
  starCount: number
  viewCount: number
  docCount: number
  liked: boolean
  starred: boolean
  ownerUsername: string
  ownerNickname: string
  ownerAvatarUrl: string
  updatedAt: string
}

/** 发现广场知识库分页查询参数 */
export interface PlazaBookQuery {
  page?: number
  size?: number
  category?: string
  sort?: PlazaSort
  keyword?: string
}
