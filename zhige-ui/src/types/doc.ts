/** 共享文档基础类型（供 markdown/renderer.ts、MarkdownPreview.vue、api/file.ts 复用） */
export interface TocItem {
  id: string
  title: string
  level: number
}

export type DropPosition = 'before' | 'inside' | 'after'

/** 图片上传响应（POST /api/files/upload） */
export interface FileUploadResult {
  id: string
  url: string
  originalName: string
  mimeType: string
  sizeBytes: number
}
