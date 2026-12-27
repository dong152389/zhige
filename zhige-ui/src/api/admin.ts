import { http } from '@/api/http'
import type { PageResult, SysConfigItem } from '@/types/api'
import type { AdminUserQuery, SysConfigUpdateItem, UserProfile } from '@/types/auth'
import type {
  AdminBookItem,
  AdminBookQuery,
  UpdateBookGovernancePayload,
} from '@/types/kb'

/** 分页查询用户列表（GET /api/admin/users） */
export async function listAdminUsers(
  params: AdminUserQuery = {},
): Promise<PageResult<UserProfile>> {
  const query: Record<string, string | number> = {}
  if (params.page !== undefined) query.page = params.page
  if (params.size !== undefined) query.size = params.size
  if (params.keyword && params.keyword.trim()) {
    query.keyword = params.keyword.trim()
  }
  if (params.status === 0 || params.status === 1) {
    query.status = params.status
  }
  return http.get<PageResult<UserProfile>>('/admin/users', { params: query })
}

/** 封禁或解封用户（PUT /api/admin/users/{userId}/status） */
export async function updateUserStatus(userId: string, status: 0 | 1): Promise<void> {
  await http.put<unknown, { status: 0 | 1 }>(
    `/admin/users/${encodeURIComponent(userId)}/status`,
    { status },
  )
}

/** 分页查询知识库治理列表（GET /api/admin/books） */
export async function listAdminBooks(
  params: AdminBookQuery = {},
): Promise<PageResult<AdminBookItem>> {
  const query: Record<string, string | number> = {}
  if (params.page !== undefined) query.page = params.page
  if (params.size !== undefined) query.size = params.size
  if (params.keyword && params.keyword.trim()) {
    query.keyword = params.keyword.trim()
  }
  if (params.auditStatus && params.auditStatus.trim()) {
    query.auditStatus = params.auditStatus.trim()
  }
  if (params.visibility && params.visibility.trim()) {
    query.visibility = params.visibility.trim()
  }
  return http.get<PageResult<AdminBookItem>>('/admin/books', { params: query })
}

/** 更新知识库广场置顶推荐或审核上下架状态（PUT /api/admin/books/{bookId}/governance） */
export async function updateBookGovernance(
  bookId: string,
  payload: UpdateBookGovernancePayload,
): Promise<void> {
  await http.put<unknown, UpdateBookGovernancePayload>(
    `/admin/books/${encodeURIComponent(bookId)}/governance`,
    payload,
  )
}

/** 获取系统全局配置（GET /api/admin/config） */
export async function getAdminConfigs(): Promise<SysConfigItem[]> {
  return http.get<SysConfigItem[]>('/admin/config')
}

/** 批量更新系统全局配置（PUT /api/admin/config） */
export async function updateAdminConfigs(configs: SysConfigUpdateItem[]): Promise<void> {
  await http.put<unknown, { configs: SysConfigUpdateItem[] }>('/admin/config', { configs })
}
