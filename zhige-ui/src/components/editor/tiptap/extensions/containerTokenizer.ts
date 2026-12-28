/**
 * 知阁嵌套 `:::` 容器块与围栏代码块统一扫描器。
 * 算法与 `src/markdown/renderer.ts` 中的 `containerPlugin` 与 `parseFenceMeta` 保持一致，
 * 在查找容器闭合行时追踪 `:::` 嵌套深度并跳过围栏代码块及 4 空格缩进代码块，避免误闭合。
 */

/** 扫描 `:::` 容器块的匹配结果 */
export interface ScannedContainerBlock {
  /** 从 `src` 起始截取的完整原始 Markdown 片段（含闭合行及可选换行符） */
  raw: string
  /** 起始围栏冒号串（例如 `:::`） */
  marker: string
  /** 起始围栏冒号数量 */
  markerCount: number
  /** 起始围栏冒号后的参数串（已去除首尾空白） */
  params: string
  /** 容器内部正文文本（不含首尾围栏行） */
  body: string
}

/** 解析后的围栏代码块元信息 */
export interface ScannedFenceMeta {
  /** 标准化小写语言标识（未声明时为空字符串） */
  lang: string
  /** 可选文件名或标签（来自 `[label]`） */
  label: string
  /** 可选高亮行规格原文（来自 `{1,3-5}`，不含花括号） */
  highlightLines: string
}

/** 扫描围栏代码块的匹配结果 */
export interface ScannedFencedCodeBlock {
  /** 从 `src` 起始截取的完整原始 Markdown 片段 */
  raw: string
  /** 围栏字符（`` ` `` 或 `~`） */
  fenceChar: string
  /** 起始围栏长度 */
  fenceLen: number
  /** 解析后的语言/标签/高亮行元信息 */
  meta: ScannedFenceMeta
  /** 代码正文（不含首尾围栏行及末尾强制附加的单个换行符） */
  code: string
}

/**
 * 逐行切分字符串，同时保留每行在原串中的起止偏移量与去除 `\r` 后的纯内容。
 *
 * @param src 原始 Markdown 字符串
 * @returns 行切片信息数组
 */
interface LineSlice {
  /** 去除行尾 `\r` 与 `\n` 的行内容 */
  text: string
  /** 行起始字符索引（含） */
  start: number
  /** 行结束字符索引（含行尾换行符，不含下一行） */
  end: number
}

/**
 * 按换行符读取从指定偏移量开始的单行切片。
 *
 * @param src 原始字符串
 * @param offset 起始索引
 * @returns 单行切片；已达末尾时返回 `null`
 */
function readLine(src: string, offset: number): LineSlice | null {
  if (offset >= src.length) return null
  const nlIndex = src.indexOf('\n', offset)
  const end = nlIndex === -1 ? src.length : nlIndex + 1
  const rawLine = nlIndex === -1 ? src.slice(offset) : src.slice(offset, nlIndex)
  const text = rawLine.endsWith('\r') ? rawLine.slice(0, -1) : rawLine
  return { text, start: offset, end }
}

/**
 * 统计行首前导空格数（制表符按 4 列估算，用于区分 4 空格缩进代码块）。
 *
 * @param line 单行文本
 * @returns 前导缩进列宽
 */
function countLeadingIndent(line: string): number {
  let indent = 0
  for (let i = 0; i < line.length; i += 1) {
    const ch = line.charCodeAt(i)
    if (ch === 0x20) indent += 1
    else if (ch === 0x09) indent += 4 - (indent % 4)
    else break
  }
  return indent
}

/**
 * 在 `src` 起始位置尝试扫描一个完整的嵌套 `:::` 容器块。
 * 仅当起始行满足 `validateParams` 且找到匹配的闭合行时返回结果，否则返回 `null`。
 *
 * @param src 待扫描的 Markdown 文本切片（从块起始位置开始）
 * @param validateParams 参数校验回调，入参为起始围栏冒号后的 trim 文本
 * @returns 扫描成功时返回容器块详情，否则返回 `null`
 */
export function scanContainerBlock(
  src: string,
  validateParams: (params: string) => boolean,
): ScannedContainerBlock | null {
  const firstLine = readLine(src, 0)
  if (!firstLine) return null

  const openIndent = countLeadingIndent(firstLine.text)
  if (openIndent >= 4) return null

  const openTrimmedLeft = firstLine.text.trimStart()
  if (!openTrimmedLeft.startsWith(':::')) return null

  const openMatch = openTrimmedLeft.match(/^(:{3,})([\s\S]*)$/)
  if (!openMatch) return null

  const marker = openMatch[1]!
  const markerCount = marker.length
  const params = (openMatch[2] ?? '').trim()
  if (!validateParams(params)) return null

  let offset = firstLine.end
  let depth = 1
  let inFence = false
  let fenceChar = ''
  let fenceLen = 0
  let closeLine: LineSlice | null = null

  while (offset < src.length) {
    const line = readLine(src, offset)
    if (!line) break
    offset = line.end

    const indent = countLeadingIndent(line.text)
    if (line.text.trim().length > 0 && indent - openIndent >= 4) {
      // 缩进超过 4 列属于缩进代码块，不参与围栏与容器配对
      continue
    }

    const trimmedLeft = line.text.trimStart()

    if (inFence) {
      const closeFenceRe = new RegExp(`^\\${fenceChar}{${fenceLen},}[ \\t]*$`)
      if (closeFenceRe.test(trimmedLeft)) {
        inFence = false
      }
      continue
    }

    const openFence = trimmedLeft.match(/^(`{3,}|~{3,})/)
    if (openFence) {
      inFence = true
      fenceChar = openFence[1]![0]!
      fenceLen = openFence[1]!.length
      continue
    }

    if (!trimmedLeft.startsWith(':::')) continue
    const markerMatch = trimmedLeft.match(/^(:{3,})([\s\S]*)$/)
    if (!markerMatch) continue

    const count = markerMatch[1]!.length
    const tail = (markerMatch[2] ?? '').trim()
    if (tail.length === 0) {
      if (count < markerCount) continue
      depth -= 1
      if (depth === 0) {
        closeLine = line
        break
      }
    } else {
      depth += 1
    }
  }

  if (!closeLine) return null

  const bodyRaw = src.slice(firstLine.end, closeLine.start)
  // 去掉容器正文末尾与闭合行之间的那一个换行符，避免序列化时多出空行
  const body = bodyRaw.replace(/\r?\n$/, '')
  return {
    raw: src.slice(0, closeLine.end),
    marker,
    markerCount,
    params,
    body,
  }
}

/**
 * 在 `src` 中查找第一个满足 `validateParams` 的 `:::` 容器起始位置索引。
 * 会自动跳过围栏代码块内部的 `:::` 行，供 marked `start(src)` 回调复用。
 *
 * @param src 剩余待词法分析的 Markdown 文本
 * @param validateParams 参数校验回调
 * @returns 首个匹配行起始索引；未找到返回 `-1`
 */
export function findContainerStart(
  src: string,
  validateParams: (params: string) => boolean,
): number {
  let offset = 0
  let inFence = false
  let fenceChar = ''
  let fenceLen = 0

  while (offset < src.length) {
    const line = readLine(src, offset)
    if (!line) break
    const trimmedLeft = line.text.trimStart()
    const indent = countLeadingIndent(line.text)

    if (indent < 4) {
      if (inFence) {
        const closeFenceRe = new RegExp(`^\\${fenceChar}{${fenceLen},}[ \\t]*$`)
        if (closeFenceRe.test(trimmedLeft)) {
          inFence = false
        }
      } else {
        const openFence = trimmedLeft.match(/^(`{3,}|~{3,})/)
        if (openFence) {
          inFence = true
          fenceChar = openFence[1]![0]!
          fenceLen = openFence[1]!.length
        } else if (trimmedLeft.startsWith(':::')) {
          const openMatch = trimmedLeft.match(/^(:{3,})([\s\S]*)$/)
          if (openMatch && validateParams((openMatch[2] ?? '').trim())) {
            return line.start
          }
        }
      }
    }

    offset = line.end
  }

  return -1
}

/**
 * 解析围栏代码块 info 字符串，例如 `ts{1,3-5} [index.ts]`。
 *
 * @param rawInfo 围栏首行标记后的信息字符串
 * @returns 解析出的语言名、文件名标签与高亮行规格字符串
 */
export function parseFenceMeta(rawInfo: string): ScannedFenceMeta {
  const trimmed = rawInfo.trim()
  let label = ''
  const withoutLabel = trimmed.replace(/\[([^\]]+)\]/, (_m, matched: string) => {
    label = matched.trim()
    return ' '
  })

  let highlightLines = ''
  const withoutHighlight = withoutLabel.replace(/\{([\d,\s-]+)\}/, (_m, spec: string) => {
    highlightLines = spec.trim()
    return ' '
  })

  const lang = withoutHighlight.trim().split(/\s+/)[0]?.toLowerCase() ?? ''
  return { lang, label, highlightLines }
}

/**
 * 根据语言名、文件名标签与高亮行规格拼接标准知阁围栏代码块 info 字符串。
 *
 * @param lang 语言标识
 * @param label 可选文件名或标签
 * @param highlightLines 可选高亮行规格（例如 `1,3-5`）
 * @returns 规范化的 info 字符串，例如 `ts{1,3-5} [index.ts]`
 */
export function formatFenceInfo(
  lang: string | null | undefined,
  label: string | null | undefined,
  highlightLines: string | null | undefined,
): string {
  const cleanLang = (lang ?? '').trim()
  const cleanHighlight = (highlightLines ?? '').trim().replace(/^\{|\}$/g, '').trim()
  const cleanLabel = (label ?? '').trim().replace(/^\[|\]$/g, '').trim()
  const head = cleanHighlight ? `${cleanLang}{${cleanHighlight}}` : cleanLang
  if (cleanLabel) {
    return head ? `${head} [${cleanLabel}]` : `[${cleanLabel}]`
  }
  return head
}

/**
 * 根据代码正文内容计算安全的围栏反引号长度（防止正文包含 ```` ``` ```` 提前闭合）。
 *
 * @param code 代码正文
 * @returns 至少为 3 的反引号数量
 */
export function computeSafeFenceLength(code: string): number {
  const matches = code.match(/`{3,}/g)
  if (!matches) return 3
  let maxLen = 2
  for (const m of matches) {
    if (m.length > maxLen) maxLen = m.length
  }
  return maxLen + 1
}

/**
 * 在 `src` 起始位置扫描围栏代码块（`` ``` `` 或 `~~~`），并按 `predicate` 过滤目标类型。
 *
 * @param src 待扫描的 Markdown 文本切片
 * @param predicate 元信息匹配谓词
 * @returns 匹配成功时返回代码块扫描结果，否则返回 `null`
 */
export function scanFencedCodeBlock(
  src: string,
  predicate: (meta: ScannedFenceMeta) => boolean,
): ScannedFencedCodeBlock | null {
  const firstLine = readLine(src, 0)
  if (!firstLine) return null

  const indent = countLeadingIndent(firstLine.text)
  if (indent >= 4) return null

  const trimmedLeft = firstLine.text.trimStart()
  const openMatch = trimmedLeft.match(/^(`{3,}|~{3,})([^\r\n]*)$/)
  if (!openMatch) return null

  const fence = openMatch[1]!
  const fenceChar = fence[0]!
  const fenceLen = fence.length
  // CommonMark 约定：反引号围栏的 info 字符串中不能包含反引号
  const info = openMatch[2] ?? ''
  if (fenceChar === '`' && info.includes('`')) return null

  const meta = parseFenceMeta(info)
  if (!predicate(meta)) return null

  let offset = firstLine.end
  let closeLine: LineSlice | null = null
  const closeRe = new RegExp(`^\\${fenceChar}{${fenceLen},}[ \\t]*$`)

  while (offset < src.length) {
    const line = readLine(src, offset)
    if (!line) break
    offset = line.end
    if (countLeadingIndent(line.text) < 4 && closeRe.test(line.text.trimStart())) {
      closeLine = line
      break
    }
  }

  const endIndex = closeLine ? closeLine.end : src.length
  const codeEndIndex = closeLine ? closeLine.start : src.length
  const code = src.slice(firstLine.end, codeEndIndex).replace(/\r?\n$/, '')

  return {
    raw: src.slice(0, endIndex),
    fenceChar,
    fenceLen,
    meta,
    code,
  }
}

/**
 * 在 `src` 中查找第一个满足 `predicate` 的围栏代码块起始索引，供 marked `start(src)` 使用。
 *
 * @param src 待检索的 Markdown 文本
 * @param predicate 元信息匹配谓词
 * @returns 首个匹配起始位置；未找到返回 `-1`
 */
export function findFencedCodeStart(
  src: string,
  predicate: (meta: ScannedFenceMeta) => boolean,
): number {
  let offset = 0
  let inFence = false
  let fenceChar = ''
  let fenceLen = 0

  while (offset < src.length) {
    const line = readLine(src, offset)
    if (!line) break
    const indent = countLeadingIndent(line.text)
    const trimmedLeft = line.text.trimStart()

    if (indent < 4) {
      if (inFence) {
        const closeRe = new RegExp(`^\\${fenceChar}{${fenceLen},}[ \\t]*$`)
        if (closeRe.test(trimmedLeft)) {
          inFence = false
        }
      } else {
        const openMatch = trimmedLeft.match(/^(`{3,}|~{3,})([^\r\n]*)$/)
        if (openMatch) {
          const fence = openMatch[1]!
          const info = openMatch[2] ?? ''
          if (!(fence[0] === '`' && info.includes('`'))) {
            const meta = parseFenceMeta(info)
            if (predicate(meta)) {
              return line.start
            }
            inFence = true
            fenceChar = fence[0]!
            fenceLen = fence.length
          }
        }
      }
    }

    offset = line.end
  }

  return -1
}

/**
 * 去除字符串外层成对的单引号或双引号。
 *
 * @param text 原始字符串
 * @returns 去除外层成对引号后的文本
 */
export function stripWrappingQuotes(text: string): string {
  const trimmed = text.trim()
  if (
    trimmed.length >= 2 &&
    ((trimmed.startsWith('"') && trimmed.endsWith('"')) ||
      (trimmed.startsWith("'") && trimmed.endsWith("'")))
  ) {
    return trimmed.slice(1, -1)
  }
  return trimmed
}
