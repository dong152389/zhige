import type { SelectOption } from 'naive-ui'

/** 单篇文章最多允许的标签数量 */
export const MAX_NOTE_TAGS = 10

/** 单个标签最大字符数 */
export const MAX_TAG_LENGTH = 24

/** 分类名称最大字符数 */
export const MAX_CATEGORY_LENGTH = 64

/**
 * 规范化标签列表：去除首尾空白、过滤空项、按大小写不敏感去重、截断长度与数量上限。
 *
 * @param raw 原始标签字符串数组
 * @returns 清洗去重后的标签数组
 */
export function normalizeTags(raw?: readonly string[] | null): string[] {
  if (!raw || raw.length === 0) return []
  const seen = new Set<string>()
  const result: string[] = []
  for (const item of raw) {
    const cleaned = item.trim().replace(/^#+/, '').replace(/[,，]/g, '').trim()
    if (!cleaned) continue
    const clipped = cleaned.slice(0, MAX_TAG_LENGTH)
    const key = clipped.toLowerCase()
    if (seen.has(key)) continue
    seen.add(key)
    result.push(clipped)
    if (result.length >= MAX_NOTE_TAGS) break
  }
  return result
}

/**
 * 规范化分类名称：去除首尾空白并按最大长度截断。
 *
 * @param raw 原始分类名称
 * @returns 规范化后的分类名称
 */
export function normalizeCategory(raw?: string | null): string {
  if (!raw) return ''
  return raw.trim().slice(0, MAX_CATEGORY_LENGTH)
}

/**
 * 判断两个标签数组内容与顺序是否完全一致。
 *
 * @param a 首个标签数组
 * @param b 第二个标签数组
 * @returns 内容与顺序完全一致时返回 true
 */
export function areTagListsEqual(a: readonly string[], b: readonly string[]): boolean {
  if (a.length !== b.length) return false
  for (let i = 0; i < a.length; i += 1) {
    if (a[i] !== b[i]) return false
  }
  return true
}

/**
 * 大小写不敏感地比较两个分类或标签名称是否等价。
 *
 * @param a 首个名称
 * @param b 第二个名称
 * @returns 均非空且忽略大小写相等时返回 true
 */
export function isTaxonomyEqual(a?: string | null, b?: string | null): boolean {
  const left = a?.trim() ?? ''
  const right = b?.trim() ?? ''
  if (!left || !right) return false
  return left.toLowerCase() === right.toLowerCase()
}

/**
 * 合并已有候选与当前值，生成去重后的 Naive UI SelectOption 列表。
 *
 * @param existing 站点已有候选值列表
 * @param current 当前已选中的值列表
 * @returns 去重后的下拉选项数组
 */
export function buildTaxonomyOptions(
  existing: readonly string[],
  current: readonly string[] = [],
): SelectOption[] {
  const seen = new Set<string>()
  const options: SelectOption[] = []
  /**
   * 去重并追加单个下拉选项。
   *
   * @param value 候选文本值
   */
  const append = (value: string): void => {
    const trimmed = value.trim()
    if (!trimmed) return
    const key = trimmed.toLowerCase()
    if (seen.has(key)) return
    seen.add(key)
    options.push({ label: trimmed, value: trimmed })
  }
  for (const item of existing) append(item)
  for (const item of current) append(item)
  return options
}
