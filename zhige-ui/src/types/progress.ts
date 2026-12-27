/** 单篇最近阅读进度条目 */
export interface ReadProgressItem {
  docId: string
  slug: string
  title: string
  sectionTitle: string
  progressPercent: number
  lastHeadingId: string
  readCount: number
  lastReadAt: string
}

/** 专题维度的阅读进度统计 */
export interface SectionProgress {
  sectionId: string
  sectionTitle: string
  firstDocSlug: string | null
  readCount: number
  totalCount: number
  percent: number
}

/** 阅读进度总览（GET /api/progress/summary） */
export interface ReadProgressSummary {
  readDocCount: number
  completedDocCount: number
  totalDocCount: number
  overallPercent: number
  recentReads: ReadProgressItem[]
  sectionProgress: SectionProgress[]
}

/** 上报阅读进度请求体（PUT /api/progress/{docId}） */
export interface UpsertReadProgressPayload {
  progressPercent: number
  lastHeadingId?: string
}
