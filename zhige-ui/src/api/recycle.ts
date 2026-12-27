import { http } from '@/api/http'
import type { RecycleNodeItem } from '@/types/recycle'

/** 获取 30 天回收站列表（GET /api/recycle） */
export async function getRecycleBin(): Promise<RecycleNodeItem[]> {
  return http.get<RecycleNodeItem[]>('/recycle')
}

/** 恢复回收站节点（POST /api/recycle/restore） */
export async function restoreRecycleNode(itemId: string): Promise<void> {
  await http.post<unknown, { itemId: string }>('/recycle/restore', { itemId })
}

/** 彻底物理删除回收站节点（DELETE /api/recycle/purge?itemId=） */
export async function purgeRecycleNode(itemId: string): Promise<void> {
  await http.delete<unknown>('/recycle/purge', {
    params: { itemId },
  })
}
