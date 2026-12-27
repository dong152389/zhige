import { http } from '@/api/http'
import type { ReadProgressSummary, UpsertReadProgressPayload } from '@/types/progress'

/** 上报当前登录用户的文档阅读进度（PUT /api/progress/{docId}） */
export async function upsertReadProgress(
  docId: string,
  payload: UpsertReadProgressPayload,
): Promise<void> {
  await http.put<unknown, UpsertReadProgressPayload>(
    `/progress/${encodeURIComponent(docId)}`,
    payload,
  )
}

/** 获取当前登录用户的阅读进度总览（GET /api/progress/summary） */
export async function getReadProgressSummary(): Promise<ReadProgressSummary> {
  return http.get<ReadProgressSummary>('/progress/summary')
}
