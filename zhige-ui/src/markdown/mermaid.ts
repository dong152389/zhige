import DOMPurify from 'dompurify'

/** 异步缓存的 Mermaid 模块 Promise */
let mermaidModulePromise: Promise<typeof import('mermaid').default> | null = null
/** 上一次初始化 Mermaid 时使用的主题模式，避免重复初始化 */
let lastThemeMode: 'light' | 'dark' | null = null
/** 图表 SVG DOM ID 自增计数器 */
let renderCounter = 0

/**
 * 将 Base64 编码字符串按 UTF-8 解码为原始文本。
 *
 * @param encoded Base64 编码后的 Mermaid 源码
 * @returns 解码后的 UTF-8 字符串，失败时返回空字符串
 */
function decodeBase64Utf8(encoded: string): string {
  try {
    const binary = atob(encoded)
    const bytes = new Uint8Array(binary.length)
    for (let i = 0; i < binary.length; i += 1) {
      bytes[i] = binary.charCodeAt(i)
    }
    return new TextDecoder('utf-8').decode(bytes)
  } catch {
    return ''
  }
}

/**
 * 对错误提示等文本进行基础 HTML 实体转义，防止注入。
 *
 * @param raw 原始文本
 * @returns 转义后的安全 HTML 文本
 */
function escapeHtml(raw: string): string {
  return raw
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;')
}

/**
 * 按需加载并按当前亮/暗主题初始化 Mermaid 实例。
 *
 * @param isDark 当前是否为暗色主题
 * @returns 已完成主题配置的 Mermaid 默认导出实例
 */
async function getMermaid(isDark: boolean): Promise<typeof import('mermaid').default> {
  if (!mermaidModulePromise) {
    mermaidModulePromise = import('mermaid').then((mod) => mod.default)
  }
  const mermaid = await mermaidModulePromise
  const themeMode: 'light' | 'dark' = isDark ? 'dark' : 'light'
  if (lastThemeMode !== themeMode) {
    mermaid.initialize({
      startOnLoad: false,
      securityLevel: 'strict',
      theme: isDark ? 'dark' : 'default',
      fontFamily:
        '"Inter", "PingFang SC", "Microsoft YaHei", -apple-system, BlinkMacSystemFont, sans-serif',
      themeVariables: isDark
        ? {
            background: '#0f1522',
            primaryColor: '#172536',
            primaryTextColor: '#e2e8f0',
            primaryBorderColor: '#2dd4bf',
            lineColor: '#64748b',
            secondaryColor: '#141c2d',
            tertiaryColor: '#0f141f',
          }
        : {
            background: '#fafafb',
            primaryColor: '#f0fdfa',
            primaryTextColor: '#0f172a',
            primaryBorderColor: '#0d9488',
            lineColor: '#64748b',
            secondaryColor: '#f1f5f9',
            tertiaryColor: '#ffffff',
          },
    })
    lastThemeMode = themeMode
  }
  return mermaid
}

/**
 * 使用 DOMPurify 清洗 Mermaid 渲染生成的 SVG，禁用危险标签与事件属性。
 *
 * @param svg Mermaid 产出的原始 SVG 字符串
 * @returns 清洗后的安全 SVG 字符串
 */
function sanitizeMermaidSvg(svg: string): string {
  return DOMPurify.sanitize(svg, {
    USE_PROFILES: { svg: true, svgFilters: true, html: true },
    ADD_TAGS: ['foreignObject'],
    FORBID_TAGS: ['script', 'iframe', 'object', 'embed', 'form', 'input', 'textarea', 'button'],
    FORBID_ATTR: ['onerror', 'onload', 'onclick', 'onmouseover', 'onfocus', 'onblur'],
  })
}

/**
 * 在容器内异步渲染所有 `.zg-mermaid[data-mermaid]` 图表节点。
 * 自动适配亮/暗主题，并对产出的 SVG 执行 DOMPurify 清洗。
 *
 * @param container 包含 Mermaid 占位节点的根 DOM 容器
 * @param isDark 当前是否为暗色主题
 * @param isStale 可选的过期检测函数，返回 true 时中止后续 DOM 写入
 */
export async function renderMermaidBlocks(
  container: HTMLElement | null,
  isDark: boolean,
  isStale?: () => boolean,
): Promise<void> {
  if (!container) return
  const blocks = Array.from(container.querySelectorAll<HTMLElement>('.zg-mermaid[data-mermaid]'))
  if (blocks.length === 0) return

  const themeKey = isDark ? 'dark' : 'light'
  const pending = blocks.filter((el) => el.dataset.renderedTheme !== themeKey)
  if (pending.length === 0) return

  let mermaid: typeof import('mermaid').default
  try {
    mermaid = await getMermaid(isDark)
  } catch {
    return
  }

  if (isStale?.()) return

  for (const el of pending) {
    if (isStale?.()) return
    const encoded = el.dataset.mermaid
    if (!encoded) continue
    const source = decodeBase64Utf8(encoded).trim()
    if (!source) continue

    renderCounter += 1
    const renderId = `zg-mermaid-svg-${renderCounter}`
    try {
      const { svg } = await mermaid.render(renderId, source)
      if (isStale?.() || !el.isConnected) return
      const cleanSvg = sanitizeMermaidSvg(svg)
      el.innerHTML = `<div class="zg-mermaid-canvas">${cleanSvg}</div>`
      el.dataset.renderedTheme = themeKey
      el.classList.remove('is-error')
      el.classList.add('is-rendered')
    } catch (error: unknown) {
      if (isStale?.() || !el.isConnected) return
      const rawMessage = error instanceof Error ? error.message : '语法解析失败'
      const shortMsg = rawMessage.split('\n')[0]?.slice(0, 140) || '语法解析失败'
      el.innerHTML =
        `<div class="zg-mermaid-error">` +
        `<div class="zg-mermaid-error-title">Mermaid 图表渲染失败</div>` +
        `<div class="zg-mermaid-error-msg">${escapeHtml(shortMsg)}</div>` +
        `</div>`
      el.dataset.renderedTheme = themeKey
      el.classList.remove('is-rendered')
      el.classList.add('is-error')
    }
  }
}
