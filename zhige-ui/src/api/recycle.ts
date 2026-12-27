import { http } from '@/api/http'
import type { RecycleNodeItem } from '@/types/recycle'

/**
 * 获取 30 天回收站列表（GET /api/recycle）
 *
 * @returns 主动删除（DIRECT）且未过期的回收站节点列表
 */
export async function getRecycleBin(): Promise<RecycleNodeItem[]> {
  return http.get<RecycleNodeItem[]>('/recycle')
}

/**
 * 恢复回收站节点（POST /api/recycle/restore）
 *
 * @param itemId 待恢复的回收站节点 ID
 */
export async function restoreRecycleNode(itemId: string): Promise<void> {
  await http.post<unknown, { itemId: string }>('/recycle/restore', { itemId })
}

/**
 * 彻底物理删除回收站节点（DELETE /api/recycle/purge?itemId=）
 *
 * @param itemId 待彻底删除的回收站节点 ID
 */
export async function purgeRecycleNode(itemId: string): Promise<void> {
  await http.delete<unknown>('/recycle/purge', {
    params: { itemId },
  })
}
