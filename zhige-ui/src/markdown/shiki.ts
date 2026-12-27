import { ref } from 'vue'
import type { BundledLanguage, Highlighter } from 'shiki'

const LIGHT_THEME = 'github-light'
const DARK_THEME = 'github-dark'

const PRELOAD_LANGS: BundledLanguage[] = [
  'javascript',
  'typescript',
  'jsx',
  'tsx',
  'json',
  'java',
  'sql',
  'yaml',
  'xml',
  'html',
  'css',
  'bash',
  'markdown',
  'python',
  'go',
  'rust',
  'dockerfile',
  'diff',
  'vue',
  'toml',
]

const LANG_ALIASES: Record<string, string> = {
  js: 'javascript',
  mjs: 'javascript',
  cjs: 'javascript',
  ts: 'typescript',
  mts: 'typescript',
  cts: 'typescript',
  py: 'python',
  sh: 'bash',
  shell: 'bash',
  zsh: 'bash',
  console: 'bash',
  yml: 'yaml',
  md: 'markdown',
  kt: 'kotlin',
  rs: 'rust',
  golang: 'go',
  docker: 'dockerfile',
  conf: 'nginx',
  htm: 'html',
  svg: 'xml',
  jsonc: 'json',
  json5: 'json',
  txt: 'text',
  text: 'text',
  plain: 'text',
  plaintext: 'text',
}

const HEX_COLOR_RE = /^#[0-9a-fA-F]{3,8}$/

/** Shiki 初始化或按需加载新语言完成后自增，供预览与阅读组件响应式重渲染 */
export const shikiReadyVersion = ref(0)

let highlighterPromise: Promise<Highlighter> | null = null
let highlighterInstance: Highlighter | null = null
let bundledLangsSet: Set<string> | null = null
const loadedLangs = new Set<string>()
const loadingLangs = new Set<string>()
const unavailableLangs = new Set<string>()

/**
 * 转义纯文本中的 HTML 特殊字符，避免高亮回退或拼接时触发 XSS。
 *
 * @param raw 原始代码文本
 * @returns 转义后的 HTML 文本
 */
function escapeHtmlText(raw: string): string {
  return raw
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
}

/**
 * 规范化代码语言标识，将常见别名（如 `js`、`ts`、`yml`）映射为 Shiki 标准语言名。
 *
 * @param rawLang 原始代码块语言字符串
 * @returns 归一化后的语言标识；空字符串返回 `'text'`
 */
export function normalizeCodeLang(rawLang: string): string {
  const cleaned = rawLang.trim().toLowerCase()
  if (!cleaned) return 'text'
  return LANG_ALIASES[cleaned] ?? cleaned
}

/**
 * 懒加载 Shiki 并初始化亮/暗双主题高亮器与预加载语言集合。
 *
 * @returns 就绪的 Shiki 高亮器实例 Promise
 */
export function ensureShikiLoaded(): Promise<Highlighter> {
  if (!highlighterPromise) {
    highlighterPromise = import('shiki')
      .then(async (shiki) => {
        bundledLangsSet = new Set(Object.keys(shiki.bundledLanguages))
        const instance = await shiki.createHighlighter({
          themes: [LIGHT_THEME, DARK_THEME],
          langs: PRELOAD_LANGS,
        })
        highlighterInstance = instance
        for (const lang of PRELOAD_LANGS) {
          loadedLangs.add(lang)
        }
        shikiReadyVersion.value += 1
        return instance
      })
      .catch((error: unknown) => {
        highlighterPromise = null
        throw error
      })
  }
  return highlighterPromise
}

/**
 * 调度后台按需加载尚未就绪的 Shiki 语言语法包；成功后自增 `shikiReadyVersion` 触发重渲染。
 *
 * @param lang 已归一化的语言标识
 */
function scheduleLoadLanguage(lang: string): void {
  if (
    !highlighterInstance ||
    !bundledLangsSet ||
    loadedLangs.has(lang) ||
    loadingLangs.has(lang) ||
    unavailableLangs.has(lang)
  ) {
    return
  }
  if (!bundledLangsSet.has(lang)) {
    unavailableLangs.add(lang)
    return
  }
  loadingLangs.add(lang)
  highlighterInstance
    .loadLanguage(lang as BundledLanguage)
    .then(() => {
      loadedLangs.add(lang)
      shikiReadyVersion.value += 1
    })
    .catch(() => {
      unavailableLangs.add(lang)
    })
    .finally(() => {
      loadingLangs.delete(lang)
    })
}

/**
 * 使用 Shiki 双主题（github-light / github-dark）将代码高亮为逐行 HTML 片段数组。
 * 若高亮器或目标语言尚未加载完毕，则触发后台加载并返回 null（调用方自动降级为转义纯文本）。
 *
 * @param code 原始代码字符串
 * @param rawLang 原始语言标识
 * @returns 逐行高亮后的 HTML 片段数组；未就绪或纯文本模式时返回 null
 */
export function highlightCodeToLines(code: string, rawLang: string): string[] | null {
  const lang = normalizeCodeLang(rawLang)
  if (lang === 'text') {
    return null
  }

  if (!highlighterInstance) {
    void ensureShikiLoaded().catch(() => {
      // 忽略加载异常，保留纯文本安全回退
    })
    return null
  }

  if (!loadedLangs.has(lang)) {
    scheduleLoadLanguage(lang)
    return null
  }

  try {
    const result = highlighterInstance.codeToTokensWithThemes(code, {
      lang: lang as BundledLanguage,
      themes: {
        light: LIGHT_THEME,
        dark: DARK_THEME,
      },
    })

    return result.map((line) => {
      if (line.length === 0) return ''
      return line
        .map((token) => {
          const styles: string[] = []
          const lightColor = token.variants.light?.color
          const darkColor = token.variants.dark?.color
          if (lightColor && HEX_COLOR_RE.test(lightColor)) {
            styles.push(`--shiki-light:${lightColor}`)
          }
          if (darkColor && HEX_COLOR_RE.test(darkColor)) {
            styles.push(`--shiki-dark:${darkColor}`)
          }
          const fontStyle = token.variants.light?.fontStyle ?? 0
          if ((fontStyle & 1) !== 0) {
            styles.push('font-style:italic')
          }
          if ((fontStyle & 2) !== 0) {
            styles.push('font-weight:600')
          }
          if ((fontStyle & 4) !== 0) {
            styles.push('text-decoration:underline')
          }
          const text = escapeHtmlText(token.content)
          if (styles.length === 0) return text
          return `<span class="shiki-tok" style="${styles.join(';')}">${text}</span>`
        })
        .join('')
    })
  } catch {
    return null
  }
}
