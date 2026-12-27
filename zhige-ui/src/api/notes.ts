import { getAccessToken, http } from '@/api/http'
import type {
  CreateNoteNodePayload,
  MoveNoteNodePayload,
  NoteDetail,
  NoteDraft,
  NotePublishResult,
  NoteTaxonomies,
  NoteTreeNode,
  NoteVersionDetail,
  NoteVersionSummary,
  NoteVisibility,
  PublishNotePayload,
  SaveNoteDraftPayload,
  UpdateNoteNodePayload,
} from '@/types/note'

/** 获取全站目录树（GET /api/notes/tree） */
export async function getNoteTree(): Promise<NoteTreeNode[]> {
  return http.get<NoteTreeNode[]>('/notes/tree', {
    skipAuthRefresh: !getAccessToken(),
  })
}

/** 获取全站已有文章分类与标签候选（GET /api/notes/taxonomies） */
export async function getNoteTaxonomies(): Promise<NoteTaxonomies> {
  return http.get<NoteTaxonomies>('/notes/taxonomies')
}

/** 按 slug 获取文章阅读详情（GET /api/notes/by-slug/{slug}） */
export async function getNoteBySlug(slug: string): Promise<NoteDetail> {
  return http.get<NoteDetail>(`/notes/by-slug/${encodeURIComponent(slug)}`, {
    skipAuthRefresh: !getAccessToken(),
  })
}

/** 新建目录节点（POST /api/notes/nodes） */
export async function createNoteNode(payload: CreateNoteNodePayload): Promise<NoteTreeNode> {
  return http.post<NoteTreeNode, CreateNoteNodePayload>('/notes/nodes', payload)
}

/** 导入单篇 Markdown 文件为草稿文档（POST /api/notes/nodes/import-md，只进不出） */
export async function importMarkdownNote(
  file: File,
  parentId?: string,
  visibility?: NoteVisibility,
): Promise<NoteTreeNode> {
  const formData = new FormData()
  formData.append('file', file)
  if (parentId && parentId !== '0') {
    formData.append('parentId', parentId)
  }
  if (visibility) {
    formData.append('visibility', visibility)
  }
  return http.post<NoteTreeNode, FormData>('/notes/nodes/import-md', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 30_000,
  })
}

/** 更新节点信息（PUT /api/notes/nodes/{nodeId}） */
export async function updateNoteNode(
  nodeId: string,
  payload: UpdateNoteNodePayload,
): Promise<NoteTreeNode> {
  return http.put<NoteTreeNode, UpdateNoteNodePayload>(
    `/notes/nodes/${encodeURIComponent(nodeId)}`,
    payload,
  )
}

/** 拖拽移动节点（PUT /api/notes/nodes/{nodeId}/move），返回最新目录树 */
export async function moveNoteNode(
  nodeId: string,
  payload: MoveNoteNodePayload,
): Promise<NoteTreeNode[]> {
  return http.put<NoteTreeNode[], MoveNoteNodePayload>(
    `/notes/nodes/${encodeURIComponent(nodeId)}/move`,
    payload,
  )
}

/** 逻辑删除节点及其子树进回收站（DELETE /api/notes/nodes/{nodeId}） */
export async function deleteNoteNode(nodeId: string): Promise<void> {
  await http.delete<unknown>(`/notes/nodes/${encodeURIComponent(nodeId)}`)
}

/** 获取文档草稿详情（GET /api/notes/{docId}/draft） */
export async function getNoteDraft(docId: string): Promise<NoteDraft> {
  return http.get<NoteDraft>(`/notes/${encodeURIComponent(docId)}/draft`)
}

/** 保存文档草稿（PUT /api/notes/{docId}/draft） */
export async function saveNoteDraft(
  docId: string,
  payload: SaveNoteDraftPayload,
): Promise<NoteDraft> {
  return http.put<NoteDraft, SaveNoteDraftPayload>(
    `/notes/${encodeURIComponent(docId)}/draft`,
    payload,
  )
}

/** 发布文档并生成快照（POST /api/notes/{docId}/publish） */
export async function publishNote(
  docId: string,
  payload?: PublishNotePayload,
): Promise<NotePublishResult> {
  return http.post<NotePublishResult, PublishNotePayload>(
    `/notes/${encodeURIComponent(docId)}/publish`,
    payload ?? {},
  )
}

/** 获取最近 50 条发布历史摘要（GET /api/notes/{docId}/versions） */
export async function listNoteVersions(docId: string): Promise<NoteVersionSummary[]> {
  return http.get<NoteVersionSummary[]>(`/notes/${encodeURIComponent(docId)}/versions`)
}

/** 获取单个历史版本正文（GET /api/notes/{docId}/versions/{versionId}） */
export async function getNoteVersion(
  docId: string,
  versionId: string,
): Promise<NoteVersionDetail> {
  return http.get<NoteVersionDetail>(
    `/notes/${encodeURIComponent(docId)}/versions/${encodeURIComponent(versionId)}`,
  )
}

/** 将历史版本回滚至当前草稿（POST /api/notes/{docId}/versions/{versionId}/restore） */
export async function restoreNoteVersion(
  docId: string,
  versionId: string,
): Promise<NoteDraft> {
  return http.post<NoteDraft>(
    `/notes/${encodeURIComponent(docId)}/versions/${encodeURIComponent(versionId)}/restore`,
  )
}
