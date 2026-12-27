import { http } from '@/api/http'
import type { ReadProgressSummary, UpsertReadProgressPayload } from '@/types/progress'

/**
 * 上报当前登录用户的文档阅读进度（PUT /api/progress/{docId}）
 *
 * @param docId 文档节点 ID
 * @param payload 阅读进度百分比及最后浏览标题锚点
 */
export async function upsertReadProgress(
  docId: string,
  payload: UpsertReadProgressPayload,
): Promise<void> {
  await http.put<unknown, UpsertReadProgressPayload>(
    `/progress/${encodeURIComponent(docId)}`,
    payload,
  )
}

/**
 * 获取当前登录用户的阅读进度总览（GET /api/progress/summary）
 *
 * @returns 阅读进度统计汇总、最近阅读列表与分专题进度
 */
export async function getReadProgressSummary(): Promise<ReadProgressSummary> {
  return http.get<ReadProgressSummary>('/progress/summary')
}
