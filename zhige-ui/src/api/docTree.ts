import { http } from '@/api/http'
import type {
  CreateDocNodePayload,
  DocTreeNode,
  MoveDocNodePayload,
  UpdateDocNodePayload,
} from '@/types/doc'

/** 获取知识库完整目录树（GET /api/books/{bookId}/tree） */
export async function getBookTree(bookId: string): Promise<DocTreeNode[]> {
  return http.get<DocTreeNode[]>(`/books/${encodeURIComponent(bookId)}/tree`)
}

/** 新建目录节点（POST /api/books/{bookId}/nodes） */
export async function createDocNode(
  bookId: string,
  payload: CreateDocNodePayload,
): Promise<DocTreeNode> {
  return http.post<DocTreeNode, CreateDocNodePayload>(
    `/books/${encodeURIComponent(bookId)}/nodes`,
    payload,
  )
}

/** 更新目录节点（PUT /api/books/{bookId}/nodes/{nodeId}） */
export async function updateDocNode(
  bookId: string,
  nodeId: string,
  payload: UpdateDocNodePayload,
): Promise<DocTreeNode> {
  return http.put<DocTreeNode, UpdateDocNodePayload>(
    `/books/${encodeURIComponent(bookId)}/nodes/${encodeURIComponent(nodeId)}`,
    payload,
  )
}

/** 移动 / 重排目录节点（PUT /api/books/{bookId}/nodes/{nodeId}/move） */
export async function moveDocNode(
  bookId: string,
  nodeId: string,
  payload: MoveDocNodePayload,
): Promise<DocTreeNode[]> {
  return http.put<DocTreeNode[], MoveDocNodePayload>(
    `/books/${encodeURIComponent(bookId)}/nodes/${encodeURIComponent(nodeId)}/move`,
    payload,
  )
}

/** 删除目录节点及其子节点并移入回收站（DELETE /api/books/{bookId}/nodes/{nodeId}） */
export async function deleteDocNode(bookId: string, nodeId: string): Promise<void> {
  await http.delete<unknown>(
    `/books/${encodeURIComponent(bookId)}/nodes/${encodeURIComponent(nodeId)}`,
  )
}

/** 导入单篇 Markdown 文件为新草稿文档（POST /api/books/{bookId}/nodes/import-md） */
export async function importMarkdownNode(
  bookId: string,
  file: File,
  parentId?: string,
): Promise<DocTreeNode> {
  const formData = new FormData()
  formData.append('file', file)
  if (parentId && parentId.trim() !== '') {
    formData.append('parentId', parentId.trim())
  }
  return http.post<DocTreeNode, FormData>(
    `/books/${encodeURIComponent(bookId)}/nodes/import-md`,
    formData,
    {
      headers: {
        'Content-Type': 'multipart/form-data',
      },
      timeout: 30_000,
    },
  )
}
