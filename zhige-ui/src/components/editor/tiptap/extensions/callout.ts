/**
 * 知阁提示信息框容器节点（Callout）。
 * 支持全部知阁语法变体与双向无损往返：
 * - 经典预设：`::: tip / info / note / warning / danger [标题]`
 * - 预设 + 图标/选项：`::: danger flag 标题`、`::: warning 标题 {color=black,icon=star,notitle}`
 * - 颜色位置语法：`::: red flag 标题`、`::: blue`、`::: #3b82f6 pin 标题`
 * - 高级选项语法：`::: {color=blue,icon=flag,title="标题",notitle} 标题`
 */
import { Node, mergeAttributes, type NodeViewRenderer } from '@tiptap/core'
import {
  CALLOUT_COLOR_NAMES,
  CALLOUT_DEFAULT_LABELS,
  CALLOUT_ICON_NAME_SET,
  CALLOUT_PRESET_COLORS,
  CALLOUT_PRESET_ICONS,
  type CalloutVariant,
} from '../constants'
import {
  findContainerStart,
  scanContainerBlock,
  stripWrappingQuotes,
} from './containerTokenizer'

/** 预设信息框语义名集合 */
const PRESET_VARIANTS = new Set<string>(['tip', 'info', 'note', 'warning', 'danger'])

/** 提示信息框扩展配置项 */
export interface CalloutOptions {
  /** 可选自定义 NodeView 渲染器（仅浏览器编辑态注入） */
  nodeView: NodeViewRenderer | null
}

/** 解析后的提示信息框头部属性结构 */
export interface ParsedCalloutHeader {
  /** 语义变体 */
  variant: CalloutVariant
  /** 自定义颜色名或十六进制色值（未显式覆盖时为 `null`） */
  color: string | null
  /** 自定义内置图标名或 Emoji（未显式覆盖时为 `null`） */
  icon: string | null
  /** 自定义标题文本 */
  title: string
  /** 是否隐藏标题栏 */
  noTitle: boolean
}

/** `{color=...,icon=...,title="...",notitle}` 选项解析结果 */
interface RawCalloutOpts {
  color?: string
  icon?: string
  title?: string
  notitle: boolean
}

/**
 * 判断单个词元是否可作为内置图标名或 Emoji。
 *
 * @param token 待校验的词元字符串
 * @returns 是否为合法图标词元
 */
function isCalloutIconToken(token: string): boolean {
  if (!token) return false
  if (CALLOUT_ICON_NAME_SET.has(token.toLowerCase())) return true
  return /\p{Extended_Pictographic}/u.test(token)
}

/**
 * 判断单个词元是否可作为颜色名或十六进制色值。
 *
 * @param token 待校验的词元字符串
 * @returns 是否为合法颜色词元
 */
function isCalloutColorToken(token: string): boolean {
  if (!token) return false
  const value = token.trim().toLowerCase()
  if (CALLOUT_COLOR_NAMES.has(value)) return true
  return /^#(?:[0-9a-f]{3}|[0-9a-f]{6})$/.test(value)
}

/**
 * 解析 `{color=blue,icon=flag,title="标题",notitle}` 形式的信息框选项串。
 *
 * @param raw 花括号内部的选项字符串
 * @returns 解析出的选项对象
 */
function parseCalloutOpts(raw: string): RawCalloutOpts {
  const options: RawCalloutOpts = { notitle: false }
  const re = /([a-zA-Z][\w-]*)(?:\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s,}]+)))?/g
  let match: RegExpExecArray | null
  while ((match = re.exec(raw)) !== null) {
    const key = (match[1] ?? '').toLowerCase()
    const value = match[2] ?? match[3] ?? match[4] ?? ''
    if (key === 'color' && value) {
      options.color = value.toLowerCase()
    } else if (key === 'icon' && value) {
      options.icon = value
    } else if (key === 'title') {
      options.title = value
    } else if (key === 'notitle') {
      options.notitle = value.toLowerCase() !== 'false'
    }
  }
  return options
}

/**
 * 按位置语法拆分可选图标与剩余标题：`[icon] [标题]`。
 * 若以引号开头，则整段视为标题以规避「标题首词恰好等于图标名」的歧义。
 *
 * @param rest 类型/颜色之后的剩余参数文本
 * @returns 拆出的图标与标题
 */
function splitLeadingIcon(rest: string): { icon?: string; title: string } {
  const trimmed = rest.trim()
  if (!trimmed) return { title: '' }
  if (trimmed.startsWith('"') || trimmed.startsWith("'")) {
    return { title: stripWrappingQuotes(trimmed) }
  }
  const match = trimmed.match(/^(\S+)(?:\s+([\s\S]*))?$/)
  const first = match?.[1] ?? ''
  if (!isCalloutIconToken(first)) {
    return { title: trimmed }
  }
  return { icon: first, title: (match?.[2] ?? '').trim() }
}

/**
 * 校验容器首行参数是否为任意合法的提示信息框语法。
 *
 * @param params 容器首行冒号后的参数文本
 * @returns 匹配预设、颜色位置语法或 `{...}` 选项语法时返回 `true`
 */
function isCalloutParams(params: string): boolean {
  const trimmed = params.trim()
  if (!trimmed) return false
  if (/^\{[^{}]*\}/.test(trimmed)) return true
  const first = trimmed.split(/\s+/)[0] ?? ''
  if (PRESET_VARIANTS.has(first)) return true
  return isCalloutColorToken(first)
}

/**
 * 将容器首行参数完整解析为结构化 Callout 属性。
 *
 * @param params 容器首行冒号后的参数文本
 * @returns 结构化的提示信息框头部属性
 */
export function parseCalloutHeader(params: string): ParsedCalloutHeader {
  const trimmed = params.trim()

  // 高级选项语法：::: {color=blue,icon=flag} 标题
  const optsOnlyMatch = trimmed.match(/^\{([^{}]*)\}\s*([\s\S]*)$/)
  if (optsOnlyMatch) {
    const opts = parseCalloutOpts(optsOnlyMatch[1] ?? '')
    let bareTitle = (optsOnlyMatch[2] ?? '').trim()
    let icon = opts.icon ?? null
    if (!icon) {
      const split = splitLeadingIcon(bareTitle)
      if (split.icon) {
        icon = split.icon
        bareTitle = split.title
      }
    }
    const resolvedTitle = (opts.title ?? bareTitle).trim()
    return {
      variant: 'custom',
      color: opts.color ?? null,
      icon,
      title: resolvedTitle,
      noTitle: opts.notitle || (!icon && !resolvedTitle),
    }
  }

  const headMatch = trimmed.match(/^(\S+)(?:\s+([\s\S]*))?$/)
  const head = headMatch?.[1] ?? ''
  const rest = (headMatch?.[2] ?? '').trim()

  // 预设语义：::: tip / info / note / warning / danger ...
  if (PRESET_VARIANTS.has(head)) {
    const variant = head as Exclude<CalloutVariant, 'custom'>
    const attrMatch = rest.match(/^(.*?)\s*\{([^{}]*)\}\s*$/)
    if (attrMatch) {
      const opts = parseCalloutOpts(attrMatch[2] ?? '')
      let bareTitle = (attrMatch[1] ?? '').trim()
      let icon = opts.icon ?? null
      if (!icon) {
        const split = splitLeadingIcon(bareTitle)
        if (split.icon) {
          icon = split.icon
          bareTitle = split.title
        }
      }
      return {
        variant,
        color: opts.color ?? null,
        icon,
        title: (opts.title ?? bareTitle).trim(),
        noTitle: opts.notitle,
      }
    }
    const split = splitLeadingIcon(rest)
    return {
      variant,
      color: null,
      icon: split.icon ?? null,
      title: split.title,
      noTitle: false,
    }
  }

  // 通用颜色位置语法：::: red flag 标题 / ::: purple（无标题无图标纯背景框）
  const split = splitLeadingIcon(rest)
  return {
    variant: 'custom',
    color: head.toLowerCase(),
    icon: split.icon ?? null,
    title: split.title,
    noTitle: !split.icon && !split.title,
  }
}

/**
 * 将提示信息框节点属性序列化为最简洁且与 `renderer.ts` 完全兼容的 `:::` 首行指令。
 *
 * @param attrs 节点属性对象
 * @returns 首行指令字符串（例如 `::: tip 注意事项`、`::: red flag 重点` 或 `::: {color=blue,notitle}`）
 */
function formatCalloutOpening(attrs: Record<string, unknown>): string {
  const rawVariant = String(attrs.variant ?? 'info')
  const variant: CalloutVariant = PRESET_VARIANTS.has(rawVariant)
    ? (rawVariant as CalloutVariant)
    : 'custom'
  const rawColor = attrs.color ? String(attrs.color).trim().toLowerCase() : ''
  const rawIcon = attrs.icon ? String(attrs.icon).trim() : ''
  const rawTitle = String(attrs.title ?? '').trim()
  const noTitle = Boolean(attrs.noTitle)

  const presetColor = variant !== 'custom' ? CALLOUT_PRESET_COLORS[variant] : ''
  const presetIcon = variant !== 'custom' ? CALLOUT_PRESET_ICONS[variant] : ''
  const defaultTitle = variant !== 'custom' ? CALLOUT_DEFAULT_LABELS[variant] : ''

  const effectiveColor = rawColor || presetColor || 'blue'
  const hasCustomColor = Boolean(rawColor && rawColor !== presetColor)
  const hasCustomIcon = Boolean(rawIcon && rawIcon !== presetIcon)

  // 隐藏标题栏（无标题无图标纯背景框）：若未保留图标且为标准颜色，优先输出最简语法 `::: purple`
  if (noTitle) {
    if (!rawIcon && isCalloutColorToken(effectiveColor)) {
      return `::: ${effectiveColor}`
    }
    const parts = [`color=${effectiveColor}`]
    if (rawIcon) parts.push(`icon=${rawIcon}`)
    parts.push('notitle')
    return `::: {${parts.join(',')}}`
  }

  // 对标题首词恰好等于图标名的情况加引号，防止位置语法误拆解
  const safeTitle =
    rawTitle && !rawIcon && isCalloutIconToken(rawTitle.split(/\s+/)[0] ?? '')
      ? `"${rawTitle}"`
      : rawTitle

  // 预设语义且未覆盖配色
  if (variant !== 'custom' && !hasCustomColor) {
    if (!hasCustomIcon) {
      if (!rawTitle || rawTitle === defaultTitle) {
        return rawTitle && rawTitle !== defaultTitle ? `::: ${variant} ${safeTitle}` : `::: ${variant}`
      }
      return `::: ${variant} ${safeTitle}`
    }
    if (!/\s/.test(rawIcon) && isCalloutIconToken(rawIcon)) {
      return rawTitle ? `::: ${variant} ${rawIcon} ${rawTitle}` : `::: ${variant} ${rawIcon}`
    }
    const parts = [`color=${effectiveColor}`, `icon="${rawIcon.replace(/"/g, '')}"`]
    return rawTitle ? `::: {${parts.join(',')}} ${rawTitle}` : `::: {${parts.join(',')}}`
  }

  // 通用颜色或覆盖了预设配色：优先输出简洁位置语法 `::: red flag 标题`
  if (isCalloutColorToken(effectiveColor) && (!rawIcon || (!/\s/.test(rawIcon) && isCalloutIconToken(rawIcon)))) {
    const segs = [effectiveColor]
    if (rawIcon) segs.push(rawIcon)
    if (safeTitle) segs.push(safeTitle)
    return `::: ${segs.join(' ')}`
  }

  // 回退为高级选项语法
  const parts = [`color=${effectiveColor}`]
  if (rawIcon) parts.push(`icon="${rawIcon.replace(/"/g, '')}"`)
  return rawTitle ? `::: {${parts.join(',')}} ${rawTitle}` : `::: {${parts.join(',')}}`
}

/**
 * 知阁提示信息框（Callout）块级容器节点定义。
 */
export const ZhigeCallout = Node.create<CalloutOptions>({
  name: 'zhigeCallout',
  priority: 91,
  group: 'block',
  content: 'block+',
  defining: true,

  addOptions() {
    return {
      nodeView: null,
    }
  },

  addAttributes() {
    return {
      variant: {
        default: 'info' as CalloutVariant,
        parseHTML: (el: HTMLElement) => el.getAttribute('data-variant') ?? 'info',
        renderHTML: (attrs: Record<string, unknown>) => ({
          'data-variant': String(attrs.variant ?? 'info'),
        }),
      },
      color: {
        default: null,
        parseHTML: (el: HTMLElement) => el.getAttribute('data-color'),
        renderHTML: (attrs: Record<string, unknown>) =>
          attrs.color ? { 'data-color': String(attrs.color) } : {},
      },
      icon: {
        default: null,
        parseHTML: (el: HTMLElement) => el.getAttribute('data-icon'),
        renderHTML: (attrs: Record<string, unknown>) =>
          attrs.icon ? { 'data-icon': String(attrs.icon) } : {},
      },
      title: {
        default: '',
        parseHTML: (el: HTMLElement) => el.getAttribute('data-title') ?? '',
        renderHTML: (attrs: Record<string, unknown>) => ({
          'data-title': String(attrs.title ?? ''),
        }),
      },
      noTitle: {
        default: false,
        parseHTML: (el: HTMLElement) => el.getAttribute('data-no-title') === 'true',
        renderHTML: (attrs: Record<string, unknown>) =>
          attrs.noTitle ? { 'data-no-title': 'true' } : {},
      },
    }
  },

  parseHTML() {
    return [{ tag: 'div[data-zg-callout]' }]
  },

  renderHTML({ HTMLAttributes }) {
    return ['div', mergeAttributes({ 'data-zg-callout': 'true', class: 'zg-callout-v2' }, HTMLAttributes), 0]
  },

  addNodeView() {
    return this.options.nodeView ?? null
  },

  markdownTokenName: 'zgCallout',

  markdownTokenizer: {
    name: 'zgCallout',
    level: 'block',
    start(src: string): number {
      return findContainerStart(src, isCalloutParams)
    },
    tokenize(src: string, _tokens, lexer) {
      const scanned = scanContainerBlock(src, isCalloutParams)
      if (!scanned) return undefined
      const header = parseCalloutHeader(scanned.params)
      const tokens = scanned.body.trim() ? lexer.blockTokens(scanned.body) : []
      return {
        type: 'zgCallout',
        raw: scanned.raw,
        variant: header.variant,
        color: header.color,
        icon: header.icon,
        title: header.title,
        noTitle: header.noTitle,
        tokens,
      }
    },
  },

  parseMarkdown(token, helpers) {
    const children = helpers.parseChildren(token.tokens ?? [])
    return helpers.createNode(
      'zhigeCallout',
      {
        variant: token.variant ?? 'info',
        color: token.color ?? null,
        icon: token.icon ?? null,
        title: String(token.title ?? ''),
        noTitle: Boolean(token.noTitle),
      },
      children.length > 0 ? children : [helpers.createNode('paragraph', undefined, [])],
    )
  },

  renderMarkdown(node, helpers) {
    const openLine = formatCalloutOpening(node.attrs ?? {})
    const inner = helpers.renderChildren(node.content ?? [], '\n\n').trim()
    return inner ? `${openLine}\n${inner}\n:::` : `${openLine}\n\n:::`
  },
})
