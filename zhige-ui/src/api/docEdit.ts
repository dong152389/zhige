import { http } from '@/api/http'
import type {
  DocDraft,
  DocPublishResult,
  DocVersionDetail,
  DocVersionSummary,
  PublishDocPayload,
  SaveDocDraftPayload,
} from '@/types/doc'

/** 获取文档草稿与元信息（GET /api/docs/{docId}/draft） */
export async function getDocDraft(docId: string): Promise<DocDraft> {
  return http.get<DocDraft>(`/docs/${encodeURIComponent(docId)}/draft`)
}

/** 保存文档草稿（PUT /api/docs/{docId}/draft） */
export async function saveDocDraft(
  docId: string,
  payload: SaveDocDraftPayload,
): Promise<DocDraft> {
  return http.put<DocDraft, SaveDocDraftPayload>(
    `/docs/${encodeURIComponent(docId)}/draft`,
    payload,
  )
}

/** 发布文档（POST /api/docs/{docId}/publish） */
export async function publishDoc(
  docId: string,
  payload?: PublishDocPayload,
): Promise<DocPublishResult> {
  return http.post<DocPublishResult, PublishDocPayload | undefined>(
    `/docs/${encodeURIComponent(docId)}/publish`,
    payload ?? {},
  )
}

/** 获取文档历史版本列表，最多最近 50 版（GET /api/docs/{docId}/versions） */
export async function listDocVersions(docId: string): Promise<DocVersionSummary[]> {
  return http.get<DocVersionSummary[]>(`/docs/${encodeURIComponent(docId)}/versions`)
}

/** 获取指定历史版本详情含正文（GET /api/docs/{docId}/versions/{versionId}） */
export async function getDocVersion(
  docId: string,
  versionId: string,
): Promise<DocVersionDetail> {
  return http.get<DocVersionDetail>(
    `/docs/${encodeURIComponent(docId)}/versions/${encodeURIComponent(versionId)}`,
  )
}

/** 将历史版本回滚至当前草稿（POST /api/docs/{docId}/versions/{versionId}/restore） */
export async function restoreDocVersion(
  docId: string,
  versionId: string,
): Promise<DocDraft> {
  return http.post<DocDraft>(
    `/docs/${encodeURIComponent(docId)}/versions/${encodeURIComponent(versionId)}/restore`,
  )
}
