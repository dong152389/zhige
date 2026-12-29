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

/**
 * 获取全站目录树（GET /api/notes/tree）
 *
 * @returns 目录树根节点列表（不含正文，冷热分离）
 */
export async function getNoteTree(): Promise<NoteTreeNode[]> {
  return http.get<NoteTreeNode[]>('/notes/tree', {
    skipAuthRefresh: !getAccessToken(),
  })
}

/**
 * 获取全站已有文章分类与标签候选（GET /api/notes/taxonomies）
 *
 * @returns 站内分类与标签候选集合
 */
export async function getNoteTaxonomies(): Promise<NoteTaxonomies> {
  return http.get<NoteTaxonomies>('/notes/taxonomies')
}

/**
 * 按 slug 获取文章阅读详情（GET /api/notes/by-slug/{slug}，需登录）
 *
 * @param slug 文档唯一路由标识
 * @returns 文章详情、大纲、面包屑及上下篇导航信息
 */
export async function getNoteBySlug(slug: string): Promise<NoteDetail> {
  return http.get<NoteDetail>(`/notes/by-slug/${encodeURIComponent(slug)}`)
}

/**
 * 新建目录节点（POST /api/notes/nodes）
 *
 * @param payload 新建节点参数（支持 DOC / GROUP / LINK）
 * @returns 创建完成的目录树节点
 */
export async function createNoteNode(payload: CreateNoteNodePayload): Promise<NoteTreeNode> {
  return http.post<NoteTreeNode, CreateNoteNodePayload>('/notes/nodes', payload)
}

/**
 * 导入单篇 Markdown 文件为草稿文档（POST /api/notes/nodes/import-md，只进不出）
 *
 * @param file 待导入的 `.md` 文件
 * @param parentId 可选目标父节点 ID（为空或 `'0'` 时置于根目录）
 * @param visibility 可选文档可见性（公开或私密）
 * @returns 新建的草稿文档节点
 */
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

/**
 * 更新节点信息（PUT /api/notes/nodes/{nodeId}）
 *
 * @param nodeId 目标节点 ID
 * @param payload 节点更新参数
 * @returns 更新后的目录树节点
 */
export async function updateNoteNode(
  nodeId: string,
  payload: UpdateNoteNodePayload,
): Promise<NoteTreeNode> {
  return http.put<NoteTreeNode, UpdateNoteNodePayload>(
    `/notes/nodes/${encodeURIComponent(nodeId)}`,
    payload,
  )
}

/**
 * 拖拽移动节点（PUT /api/notes/nodes/{nodeId}/move），返回最新目录树。
 *
 * @param nodeId 待移动的节点 ID
 * @param payload 目标父节点 ID 与目标同级索引
 * @returns 重排后的最新全站目录树
 */
export async function moveNoteNode(
  nodeId: string,
  payload: MoveNoteNodePayload,
): Promise<NoteTreeNode[]> {
  return http.put<NoteTreeNode[], MoveNoteNodePayload>(
    `/notes/nodes/${encodeURIComponent(nodeId)}/move`,
    payload,
  )
}

/**
 * 逻辑删除节点及其子树进回收站（DELETE /api/notes/nodes/{nodeId}）
 *
 * @param nodeId 待删除的节点 ID
 */
export async function deleteNoteNode(nodeId: string): Promise<void> {
  await http.delete<unknown>(`/notes/nodes/${encodeURIComponent(nodeId)}`)
}

/**
 * 获取文档草稿详情（GET /api/notes/{docId}/draft）
 *
 * @param docId 文档节点 ID
 * @returns 文档草稿与发布状态信息
 */
export async function getNoteDraft(docId: string): Promise<NoteDraft> {
  return http.get<NoteDraft>(`/notes/${encodeURIComponent(docId)}/draft`)
}

/**
 * 保存文档草稿（PUT /api/notes/{docId}/draft）
 *
 * @param docId 文档节点 ID
 * @param payload 待保存的草稿标题、正文与分类标签信息
 * @returns 保存后的最新草稿详情
 */
export async function saveNoteDraft(
  docId: string,
  payload: SaveNoteDraftPayload,
): Promise<NoteDraft> {
  return http.put<NoteDraft, SaveNoteDraftPayload>(
    `/notes/${encodeURIComponent(docId)}/draft`,
    payload,
  )
}

/**
 * 放弃未发布的草稿修改，还原为当前已发布版本（POST /api/notes/{docId}/draft/discard）
 *
 * @param docId 文档节点 ID
 * @returns 还原后的最新草稿详情
 */
export async function discardNoteDraft(docId: string): Promise<NoteDraft> {
  return http.post<NoteDraft>(`/notes/${encodeURIComponent(docId)}/draft/discard`)
}

/**
 * 发布文档并生成快照（POST /api/notes/{docId}/publish）
 *
 * @param docId 文档节点 ID
 * @param payload 可选的发布变更说明、可见性及分类标签
 * @returns 发布结果与最新版本号、大纲及字数统计
 */
export async function publishNote(
  docId: string,
  payload?: PublishNotePayload,
): Promise<NotePublishResult> {
  return http.post<NotePublishResult, PublishNotePayload>(
    `/notes/${encodeURIComponent(docId)}/publish`,
    payload ?? {},
  )
}

/**
 * 获取最近 50 条发布历史摘要（GET /api/notes/{docId}/versions）
 *
 * @param docId 文档节点 ID
 * @returns 历史版本摘要列表（不含正文）
 */
export async function listNoteVersions(docId: string): Promise<NoteVersionSummary[]> {
  return http.get<NoteVersionSummary[]>(`/notes/${encodeURIComponent(docId)}/versions`)
}

/**
 * 获取单个历史版本正文（GET /api/notes/{docId}/versions/{versionId}）
 *
 * @param docId 文档节点 ID
 * @param versionId 历史版本记录 ID
 * @returns 含正文的历史版本详情
 */
export async function getNoteVersion(
  docId: string,
  versionId: string,
): Promise<NoteVersionDetail> {
  return http.get<NoteVersionDetail>(
    `/notes/${encodeURIComponent(docId)}/versions/${encodeURIComponent(versionId)}`,
  )
}

/**
 * 将历史版本回滚至当前草稿（POST /api/notes/{docId}/versions/{versionId}/restore）
 *
 * @param docId 文档节点 ID
 * @param versionId 待回滚的历史版本 ID
 * @returns 回滚后的最新草稿详情
 */
export async function restoreNoteVersion(
  docId: string,
  versionId: string,
): Promise<NoteDraft> {
  return http.post<NoteDraft>(
    `/notes/${encodeURIComponent(docId)}/versions/${encodeURIComponent(versionId)}/restore`,
  )
}
