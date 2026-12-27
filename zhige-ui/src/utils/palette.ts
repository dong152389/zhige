/**
 * 全站 8 色语义调色板工具模块。
 * 基于确定性 FNV-1a 哈希将任意分类、标签或专题名称稳定映射至平台策划的 8 个协调色相（0..7），
 * 并输出绑定至 `:root` / `.dark` CSS 变量的局部样式对象，实现亮暗主题零冗余自动切换。
 */

/** 平台策划的 8 色相索引类型（对应 `--zg-hue-{0..7}-*`）。 */
export type HueIndex = 0 | 1 | 2 | 3 | 4 | 5 | 6 | 7

/** 局部色相 CSS 自定义属性对象类型，可直接绑定至 Vue 模板 `:style` 属性。 */
export type HueStyleVars = Record<string, string>

/** 色相总数常量。 */
const HUE_COUNT = 8

/**
 * 亮色纸感主题下的词云调色板。
 * 前 8 项严格对齐 `--zg-hue-{0..7}-solid`，确保词云与文章标签色相一致；
 * 额外追加祖母绿（Emerald）与洋红（Fuchsia）供词云扩展场景复用。
 */
export const WORDCLOUD_LIGHT_COLORS: readonly string[] = [
  '#0D9488',
  '#2563EB',
  '#7C3AED',
  '#D97706',
  '#EA580C',
  '#E11D48',
  '#0891B2',
  '#4F46E5',
  '#059669',
  '#C026D3',
]

/**
 * 深邃暗黑主题下的词云调色板。
 * 前 8 项严格对齐 `.dark` 下的 `--zg-hue-{0..7}-solid`，确保词云与文章标签色相一致；
 * 额外追加祖母绿（Emerald）与洋红（Fuchsia）供词云扩展场景复用。
 */
export const WORDCLOUD_DARK_COLORS: readonly string[] = [
  '#2DD4BF',
  '#60A5FA',
  '#A78BFA',
  '#FBBF24',
  '#FB923C',
  '#FB7185',
  '#22D3EE',
  '#818CF8',
  '#34D399',
  '#E879F9',
]

/**
 * 对输入键名执行规范化（去首尾空白并转小写）及 FNV-1a 32 位哈希，映射为稳定的 8 色相索引。
 * 同一分类、标签或专题名称在全站任意视图、任意重绘中始终得到相同的色相。
 *
 * @param key 分类名称、标签名称或专题标题
 * @returns 位于 `0..7` 的确定性色相索引
 */
export function hashHueIndex(key: string): HueIndex {
  const normalized = key.trim().toLowerCase()
  let hash = 0x811c9dc5
  for (let i = 0; i < normalized.length; i += 1) {
    hash ^= normalized.charCodeAt(i)
    hash = Math.imul(hash, 0x01000193)
  }
  return ((hash >>> 0) % HUE_COUNT) as HueIndex
}

/**
 * 根据键名生成绑定局部 `--zg-item-*` CSS 自定义属性的样式对象。
 * 组件只需在模板上绑定 `:style="getHueStyle(name)"`，在 CSS 中消费 `var(--zg-item-*)`，
 * 即可在亮色纸感与深邃暗黑主题之间自动切换，无需编写重复色相类名。
 *
 * @param key 分类名称、标签名称或专题标题
 * @returns 映射 `--zg-item-solid`、`--zg-item-text`、`--zg-item-bg`、`--zg-item-bg-hover`、`--zg-item-border`、`--zg-item-on-solid` 的样式对象
 */
export function getHueStyle(key: string): HueStyleVars {
  const idx = hashHueIndex(key)
  return {
    '--zg-item-solid': `var(--zg-hue-${idx}-solid)`,
    '--zg-item-text': `var(--zg-hue-${idx}-text)`,
    '--zg-item-bg': `var(--zg-hue-${idx}-bg)`,
    '--zg-item-bg-hover': `var(--zg-hue-${idx}-bg-hover)`,
    '--zg-item-border': `var(--zg-hue-${idx}-border)`,
    '--zg-item-on-solid': `var(--zg-hue-${idx}-on-solid)`,
  }
}

/**
 * 解析 ECharts 标签词云中指定标签的确定性十六进制色值。
 * 使用 `hashHueIndex(tagName)` 索引前 8 色，保证词云中的标签颜色与文章列表标签 pill 色相完全一致。
 *
 * @param tagName 标签名称
 * @param isDark 当前是否处于暗黑主题
 * @returns 十六进制颜色字符串
 */
export function resolveWordCloudColor(tagName: string, isDark: boolean): string {
  const palette = isDark ? WORDCLOUD_DARK_COLORS : WORDCLOUD_LIGHT_COLORS
  const idx = hashHueIndex(tagName)
  return palette[idx] ?? (isDark ? '#2DD4BF' : '#0D9488')
}
