import { http } from '@/api/http'
import type { RecycleBinData, RecycleItemType } from '@/types/recycle'

/** 获取当前用户的 30 天回收站列表（GET /api/recycle） */
export async function getRecycleBin(): Promise<RecycleBinData> {
  return http.get<RecycleBinData>('/recycle')
}

/** 恢复回收站条目（POST /api/recycle/restore） */
export async function restoreRecycleItem(
  itemType: RecycleItemType,
  itemId: string,
): Promise<void> {
  await http.post<unknown, { itemType: RecycleItemType; itemId: string }>(
    '/recycle/restore',
    { itemType, itemId },
  )
}

/** 彻底物理删除回收站条目（DELETE /api/recycle/purge?itemType=&itemId=） */
export async function purgeRecycleItem(
  itemType: RecycleItemType,
  itemId: string,
): Promise<void> {
  await http.delete<unknown>('/recycle/purge', {
    params: { itemType, itemId },
  })
}
