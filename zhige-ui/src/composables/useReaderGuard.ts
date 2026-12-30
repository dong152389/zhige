/**
 * 门户阅读页内容防爬与版权保护组合式函数。
 * <p>
 * 仅用于门户阅读页（`/notes/:slug`），绝不作用于管理后台编辑器：
 * 1) 在正文容器之上叠加极淡自愈式动态 Canvas 斜向水印（MutationObserver 监控防删改）；
 * 2) 拦截快捷键另存网页（Ctrl/Cmd+S）、打印导出（Ctrl/Cmd+P）、查看源码（Ctrl/Cmd+U）与图片拖拽保存；
 * 3) 对正文大段批量复制执行保护（完整放行代码块内代码复制，保证技术阅读体验）。
 */
import { onBeforeUnmount, onMounted, watch, type Ref } from 'vue'
import { toastWarning } from '@/utils/feedback'

/** 门户阅读保护参数配置 */
export interface ReaderGuardOptions {
  /** 正文宿主容器 DOM 引用 */
  containerRef: Ref<HTMLElement | null>
  /** 水印显示文本（如站点名称与当前访问者账号） */
  watermarkText: Ref<string>
  /** 当前文章标题（用于版权溯源提示） */
  articleTitle: Ref<string>
  /** 是否启用阅读防爬保护（管理员进入原地编辑态时自动暂停，退出后恢复） */
  enabled?: Ref<boolean>
}

const WATERMARK_ATTR = 'data-zg-wm-layer'
const MAX_FREE_PROSE_COPY_CHARS = 120
const BLOCK_BULK_COPY_CHARS = 600

/**
 * 使用离屏 Canvas 生成极淡斜向防篡改平铺水印 DataURL。
 *
 * @param text   水印主文案
 * @param isDark 当前是否处于暗黑主题
 * @returns PNG DataURL 字符串
 */
function createWatermarkDataUrl(text: string, isDark: boolean): string {
  const canvas = document.createElement('canvas')
  const width = 320
  const height = 210
  canvas.width = width
  canvas.height = height

  const ctx = canvas.getContext('2d')
  if (!ctx) return ''

  ctx.clearRect(0, 0, width, height)
  ctx.translate(width / 2, height / 2)
  ctx.rotate((-24 * Math.PI) / 180)
  ctx.font = '500 12px -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif'
  ctx.fillStyle = isDark ? 'rgba(226, 232, 240, 0.045)' : 'rgba(15, 23, 42, 0.042)'
  ctx.textAlign = 'center'
  ctx.textBaseline = 'middle'
  ctx.fillText(text, 0, -10)
  ctx.font = '400 10.5px ui-monospace, SFMono-Regular, Menlo, monospace'
  ctx.fillText(new Date().toISOString().slice(0, 10), 0, 10)
  return canvas.toDataURL('image/png')
}

/**
 * 判断当前选区是否完全位于代码块（pre / code）内部，若是则放行开发者正常复制代码。
 *
 * @param selection 当前浏览器文本选区对象
 * @returns 选区全部在代码块内返回 true
 */
function isSelectionInsideCodeBlock(selection: Selection): boolean {
  const anchorEl =
    selection.anchorNode instanceof Element
      ? selection.anchorNode
      : selection.anchorNode?.parentElement
  const focusEl =
    selection.focusNode instanceof Element
      ? selection.focusNode
      : selection.focusNode?.parentElement
  if (!anchorEl || !focusEl) return false
  return Boolean(anchorEl.closest('pre, .zg-code-block')) && Boolean(focusEl.closest('pre, .zg-code-block'))
}

/**
 * 在门户阅读容器上启用自愈水印、防保存打印快捷键、图片防拖拽与长文批量复制保护。
 *
 * @param options 容器引用与水印/标题响应源
 */
export function useReaderGuard(options: ReaderGuardOptions): void {
  let watermarkEl: HTMLDivElement | null = null
  let domObserver: MutationObserver | null = null
  let themeObserver: MutationObserver | null = null
  let syncingWatermark = false

  /** 判断当前是否处于启用阅读保护的激活态 */
  function isGuardEnabled(): boolean {
    return options.enabled ? options.enabled.value : true
  }

  /** 卸载当前水印节点并停止 DOM 防篡改监听 */
  function teardownWatermark(): void {
    domObserver?.disconnect()
    domObserver = null
    watermarkEl?.remove()
    watermarkEl = null
  }

  /** 在目标容器内挂载或刷新自愈式水印层 */
  function mountOrRefreshWatermark(): void {
    if (!isGuardEnabled()) {
      teardownWatermark()
      return
    }
    const host = options.containerRef.value
    if (!host || syncingWatermark) return

    syncingWatermark = true
    try {
      const computedPos = window.getComputedStyle(host).position
      if (computedPos === 'static') {
        host.style.position = 'relative'
      }

      const isDark = document.documentElement.classList.contains('dark')
      const label = options.watermarkText.value.trim() || '知阁 · 仅限授权阅读'
      const dataUrl = createWatermarkDataUrl(label, isDark)

      if (!watermarkEl || !host.contains(watermarkEl)) {
        const existing = host.querySelector(`[${WATERMARK_ATTR}="1"]`)
        if (existing) existing.remove()
        watermarkEl = document.createElement('div')
        watermarkEl.setAttribute(WATERMARK_ATTR, '1')
        watermarkEl.setAttribute('aria-hidden', 'true')
        host.appendChild(watermarkEl)
      }

      watermarkEl.style.cssText = [
        'position: absolute',
        'inset: 0',
        'z-index: 2',
        'pointer-events: none',
        'user-select: none',
        '-webkit-user-select: none',
        'background-repeat: repeat',
        `background-image: url("${dataUrl}")`,
        'background-size: 320px 210px',
        'opacity: 1',
        'display: block',
        'visibility: visible',
      ].join(' !important; ') + ' !important;'
    } finally {
      syncingWatermark = false
    }
  }

  /** 启动 MutationObserver 监听，防止通过开发者工具隐藏或删除水印层 */
  function startDomObserver(): void {
    domObserver?.disconnect()
    if (!isGuardEnabled()) return
    const host = options.containerRef.value
    if (!host) return

    domObserver = new MutationObserver(() => {
      if (syncingWatermark || !isGuardEnabled()) return
      if (!watermarkEl || !host.contains(watermarkEl)) {
        mountOrRefreshWatermark()
        return
      }
      const style = window.getComputedStyle(watermarkEl)
      if (style.display === 'none' || style.visibility === 'hidden' || Number(style.opacity) < 0.9) {
        mountOrRefreshWatermark()
      }
    })
    domObserver.observe(host, {
      childList: true,
      subtree: true,
      attributes: true,
      attributeFilter: ['style', 'class', 'hidden'],
    })
  }

  /** 拦截保存网页、打印导出及查看源码快捷键 */
  function handleKeyDown(event: KeyboardEvent): void {
    if (!isGuardEnabled()) return
    const mod = event.ctrlKey || event.metaKey
    if (!mod) return
    const key = event.key.toLowerCase()
    if (key === 's' || key === 'p' || key === 'u') {
      event.preventDefault()
      event.stopPropagation()
      toastWarning('为保护内容安全，当前阅读页已禁用保存、打印与导出操作')
    }
  }

  /** 拦截正文内图片右键保存与拖拽另存 */
  function handleContextMenu(event: MouseEvent): void {
    if (!isGuardEnabled()) return
    const target = event.target as HTMLElement | null
    if (!target) return
    if (target.tagName === 'IMG' && options.containerRef.value?.contains(target)) {
      event.preventDefault()
    }
  }

  /** 拦截正文内图片拖拽行为 */
  function handleDragStart(event: DragEvent): void {
    if (!isGuardEnabled()) return
    const target = event.target as HTMLElement | null
    if (target && target.tagName === 'IMG' && options.containerRef.value?.contains(target)) {
      event.preventDefault()
    }
  }

  /** 对门户正文区的大段非代码复制进行节制保护（代码块内复制完全放行） */
  function handleCopy(event: ClipboardEvent): void {
    if (!isGuardEnabled()) return
    const host = options.containerRef.value
    if (!host) return
    const selection = window.getSelection()
    if (!selection || selection.isCollapsed) return

    const anchorNode = selection.anchorNode
    if (!anchorNode || !host.contains(anchorNode)) return
    if (isSelectionInsideCodeBlock(selection)) return

    const selectedText = selection.toString()
    if (selectedText.length > BLOCK_BULK_COPY_CHARS) {
      event.preventDefault()
      toastWarning('当前阅读页禁止大段批量复制正文，请通过代码块复制按钮复制代码片段')
      return
    }

    if (selectedText.length > MAX_FREE_PROSE_COPY_CHARS && event.clipboardData) {
      event.preventDefault()
      const title = options.articleTitle.value || '知阁笔记'
      const notice = `\n\n---\n摘自《${title}》（${window.location.href}）· 版权受保护，禁止自动化采集与未经授权转载。`
      event.clipboardData.setData('text/plain', selectedText + notice)
    }
  }

  watch(
    () => [options.containerRef.value, options.watermarkText.value, isGuardEnabled()],
    () => {
      if (!isGuardEnabled()) {
        teardownWatermark()
        return
      }
      mountOrRefreshWatermark()
      startDomObserver()
    },
    { flush: 'post' },
  )

  onMounted(() => {
    mountOrRefreshWatermark()
    startDomObserver()

    themeObserver = new MutationObserver(() => {
      mountOrRefreshWatermark()
    })
    themeObserver.observe(document.documentElement, {
      attributes: true,
      attributeFilter: ['class'],
    })

    window.addEventListener('keydown', handleKeyDown, true)
    document.addEventListener('contextmenu', handleContextMenu)
    document.addEventListener('dragstart', handleDragStart)
    document.addEventListener('copy', handleCopy)
  })

  onBeforeUnmount(() => {
    domObserver?.disconnect()
    themeObserver?.disconnect()
    watermarkEl?.remove()
    watermarkEl = null
    window.removeEventListener('keydown', handleKeyDown, true)
    document.removeEventListener('contextmenu', handleContextMenu)
    document.removeEventListener('dragstart', handleDragStart)
    document.removeEventListener('copy', handleCopy)
  })
}
