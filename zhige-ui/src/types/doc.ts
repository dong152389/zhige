/** 文档大纲标题项（供 markdown/renderer.ts 与阅读端大纲组件复用） */
export interface TocItem {
  id: string
  title: string
  level: number
}

/** 目录树拖拽放置相对位置 */
export type DropPosition = 'before' | 'inside' | 'after'

/** 图片上传响应（POST /api/files/upload） */
export interface FileUploadResult {
  id: string
  url: string
  originalName: string
  mimeType: string
  sizeBytes: number
}
