import DOMPurify from 'dompurify'

let mermaidModulePromise: Promise<typeof import('mermaid').default> | null = null
let lastThemeMode: 'light' | 'dark' | null = null
let renderCounter = 0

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

function escapeHtml(raw: string): string {
  return raw
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;')
}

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
