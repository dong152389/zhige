package com.zhige.app.markdown

import java.util.Locale

/**
 * 知阁原生 Markdown 扩展解析器。
 *
 * 完整支持 CommonMark/GFM 核心块与行内语法，以及知阁全量扩展：
 * - 遗留 HTML 兼容预处理（[LegacyCompatPreprocessor]）
 * - 经典与 V2 嵌套 Callout（`::: tip/info/note/warning/danger/details/theorem`、位置色板与图标、`{color=,icon=,title=,notitle}`）
 * - 对齐容器（`::: center/right/left/justify`）
 * - 代码分组（`::: code-group`）、文件名与行高亮元数据（`` ```lang{1,3-5} [Label] ``）
 * - Mermaid 图表块与 KaTeX 块级/行内数学公式
 * - YAML 卡片列表（`::: cardList` / `::: cardImgList`）
 * - 与后端 `MarkdownTocExtractor` 100% 一致的 `H2`–`H4` 大纲提取与锚点去重算法
 */
object MarkdownParser {

    private val PRESET_DEFAULTS = mapOf(
        "tip" to Triple("提示", "green", "bulb"),
        "info" to Triple("说明", "blue", "info"),
        "note" to Triple("笔记", "purple", "note"),
        "warning" to Triple("注意", "orange", "warn"),
        "danger" to Triple("警告", "red", "x"),
        "details" to Triple("详情", "gray", "info"),
        "theorem" to Triple("定理", "purple", "book"),
    )

    private val NAMED_COLORS = setOf(
        "black", "gray", "grey", "blue", "green", "orange", "red", "purple", "cyan", "yellow", "pink",
    )

    private val BUILTIN_ICONS = setOf(
        "flag", "warn", "info", "check", "star", "pin", "fire", "bulb", "note", "question",
        "heart", "zap", "bell", "book", "code", "clock", "link", "bookmark", "shield", "x",
    )

    private val HEX_COLOR_REGEX = Regex("^#(?:[0-9a-fA-F]{3}|[0-9a-fA-F]{6})$")
    private val HEADING_REGEX = Regex("^(#{1,6})\\s+(.+?)\\s*#*$")
    private val THEMATIC_BREAK_REGEX = Regex("^(?:\\s*[-*_]\\s*){3,}$")
    private val STANDALONE_IMAGE_REGEX = Regex("^!\\[([^\\]]*)\\]\\(([^)\\s]+)(?:\\s+\"[^\"]*\")?\\)$")
    private val UNORDERED_LIST_REGEX = Regex("^([ \\t]*)[-*+]\\s+(.*)$")
    private val ORDERED_LIST_REGEX = Regex("^([ \\t]*)(\\d+)[.)]\\s+(.*)$")
    private val TASK_PREFIX_REGEX = Regex("^\\[([ xX])\\]\\s+(.*)$")
    private val TABLE_DIVIDER_REGEX = Regex("^(?:\\|?(?:\\s*:?-+:?\\s*\\|)+\\s*:?-+:?\\s*\\|?|\\|\\s*:?-+:?\\s*\\|)$")

    // 预编译全部 Android ICU 兼容正则（所有字面量 `{`、`}`、`[`、`]` 均显式转义，避免 Android ICU4C 抛出 PatternSyntaxException）
    private val SLUG_STRIP_REGEX = Regex("[^\\p{L}\\p{N}\\s_-]")
    private val SLUG_HYPHEN_REGEX = Regex("[\\s-]+")
    private val CLEAN_IMAGE_REGEX = Regex("!\\[([^\\]]*)\\]\\([^)]*\\)")
    private val CLEAN_LINK_REGEX = Regex("\\[([^\\]]*)\\]\\([^)]*\\)")
    private val CLEAN_CODE_REGEX = Regex("`([^`]*)`")
    private val CLEAN_COLOR_REGEX = Regex("\\{\\{color:[^|]+\\|([^\\}]*)\\}\\}")
    private val CLEAN_MARK_REGEX = Regex("==([^=]+)==")
    private val CLEAN_BOLD_AST_REGEX = Regex("\\*\\*([^*]+)\\*\\*")
    private val CLEAN_BOLD_UND_REGEX = Regex("__([^_]+)__")
    private val CLEAN_DEL_REGEX = Regex("~~([^~]+)~~")
    private val CLEAN_ITALIC_AST_REGEX = Regex("\\*([^*]+)\\*")
    private val CLEAN_ITALIC_UND_REGEX = Regex("_([^_]+)_")
    private val CALLOUT_LEADING_OPT_REGEX = Regex("^\\{([^\\}]*)\\}\\s*(.*)$")
    private val CALLOUT_TRAILING_OPT_REGEX = Regex("^(.*?)\\s*\\{([^\\}]*)\\}$")
    private val CALLOUT_TOKEN_REGEX = Regex("""(\w+)\s*(?:=\s*(?:"([^"]*)"|'([^']*)'|([^\s,]+)))?""")
    private val FENCE_LABEL_REGEX = Regex("\\[([^\\]]+)\\]")
    private val FENCE_HIGHLIGHT_REGEX = Regex("\\{([0-9,\\-\\s]+)\\}")
    private val FENCE_STRIP_BRACKET_REGEX = Regex("\\[[^\\]]+\\]")
    private val FENCE_STRIP_BRACE_REGEX = Regex("\\{[^\\}]+\\}")
    private val TABLE_CELL_SPLIT_REGEX = Regex("(?<!\\\\)\\|")
    private val PURE_NUMBER_REGEX = Regex("^\\d+(?:[.,]\\d+)*$")

    /**
     * 汇总本解析器使用的全部预编译正则（供单元测试统一校验 Android ICU 语法合规性）。
     */
    internal val allCompiledRegexes: List<Regex>
        get() = listOf(
            HEX_COLOR_REGEX,
            HEADING_REGEX,
            THEMATIC_BREAK_REGEX,
            STANDALONE_IMAGE_REGEX,
            UNORDERED_LIST_REGEX,
            ORDERED_LIST_REGEX,
            TASK_PREFIX_REGEX,
            TABLE_DIVIDER_REGEX,
            SLUG_STRIP_REGEX,
            SLUG_HYPHEN_REGEX,
            CLEAN_IMAGE_REGEX,
            CLEAN_LINK_REGEX,
            CLEAN_CODE_REGEX,
            CLEAN_COLOR_REGEX,
            CLEAN_MARK_REGEX,
            CLEAN_BOLD_AST_REGEX,
            CLEAN_BOLD_UND_REGEX,
            CLEAN_DEL_REGEX,
            CLEAN_ITALIC_AST_REGEX,
            CLEAN_ITALIC_UND_REGEX,
            CALLOUT_LEADING_OPT_REGEX,
            CALLOUT_TRAILING_OPT_REGEX,
            CALLOUT_TOKEN_REGEX,
            FENCE_LABEL_REGEX,
            FENCE_HIGHLIGHT_REGEX,
            FENCE_STRIP_BRACKET_REGEX,
            FENCE_STRIP_BRACE_REGEX,
            TABLE_CELL_SPLIT_REGEX,
            PURE_NUMBER_REGEX,
        )

    /**
     * 将原始 Markdown 文本解析为结构化 [MarkdownDocument]（含块列表与 TOC 大纲）。
     *
     * @param raw 原始 Markdown 正文
     * @return 解析结果文档
     */
    fun parse(raw: String): MarkdownDocument {
        val preprocessed = LegacyCompatPreprocessor.preprocess(raw)
        val lines = preprocessed.split('\n')
        val usedAnchorIds = mutableSetOf<String>()
        val toc = mutableListOf<TocEntry>()
        val blocks = parseBlocks(
            lines = lines,
            insideContainer = false,
            usedAnchorIds = usedAnchorIds,
            tocCollector = toc,
        )
        return MarkdownDocument(blocks = blocks, toc = toc)
    }

    /**
     * 安全解析 Markdown 正文：发生异常时优雅降级为纯文本段落，防止任何畸形输入导致界面闪退。
     *
     * @param raw 原始 Markdown 正文
     * @return 解析结果文档
     */
    fun parseSafely(raw: String): MarkdownDocument {
        return try {
            parse(raw)
        } catch (ex: Throwable) {
            com.zhige.app.core.log.ZhiGeLog.e("知阁Markdown解析", "Markdown 解析发生异常，已降级为纯文本展示：${ex.message}", ex)
            MarkdownDocument(
                blocks = listOf(MarkdownBlock.Paragraph(listOf(InlineNode.Text(raw)))),
                toc = emptyList(),
            )
        }
    }

    /**
     * 与后端 `MarkdownTocExtractor` 保持 100% 一致的标题锚点生成与去重算法。
     *
     * @param title   原始标题文本（可含简单行内 Markdown 语法）
     * @param usedIds 当前文档已占用锚点集合（调用后会自动写入新分配 ID）
     * @return 文档内唯一锚点 ID
     */
    fun slugifyHeading(title: String, usedIds: MutableSet<String>): String {
        val cleaned = cleanInlineTitle(title)
        val lower = cleaned.lowercase(Locale.ROOT).trim()
        val stripped = SLUG_STRIP_REGEX.replace(lower, "")
        val hyphenated = SLUG_HYPHEN_REGEX.replace(stripped, "-")
        val base = hyphenated.trim('-').ifEmpty { "heading" }
        var candidate = base
        var seq = 1
        while (!usedIds.add(candidate)) {
            candidate = "$base-$seq"
            seq++
        }
        return candidate
    }

    /**
     * 清理标题中的行内 Markdown 语法符号以获得纯文本标题。
     *
     * @param raw 原始标题文本
     * @return 纯文本标题
     */
    fun cleanInlineTitle(raw: String): String {
        var text = raw.trim()
        text = CLEAN_IMAGE_REGEX.replace(text, "$1")
        text = CLEAN_LINK_REGEX.replace(text, "$1")
        text = CLEAN_CODE_REGEX.replace(text, "$1")
        text = CLEAN_COLOR_REGEX.replace(text, "$1")
        text = CLEAN_MARK_REGEX.replace(text, "$1")
        text = CLEAN_BOLD_AST_REGEX.replace(text, "$1")
        text = CLEAN_BOLD_UND_REGEX.replace(text, "$1")
        text = CLEAN_DEL_REGEX.replace(text, "$1")
        text = CLEAN_ITALIC_AST_REGEX.replace(text, "$1")
        text = CLEAN_ITALIC_UND_REGEX.replace(text, "$1")
        return text.trim()
    }

    /**
     * 递归解析块级行序列。
     *
     * @param lines           当前层文本行
     * @param insideContainer 是否处于 `:::` 容器内部
     * @param usedAnchorIds   文档级唯一锚点去重集合
     * @param tocCollector    大纲收集器（仅顶层非容器模式收集）
     * @return 解析出的块级节点列表
     */
    private fun parseBlocks(
        lines: List<String>,
        insideContainer: Boolean,
        usedAnchorIds: MutableSet<String>,
        tocCollector: MutableList<TocEntry>?,
    ): List<MarkdownBlock> {
        val result = mutableListOf<MarkdownBlock>()
        var i = 0

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            // 1. 空行跳过
            if (trimmed.isEmpty()) {
                i++
                continue
            }

            // 2. 自定义容器 `:::`（支持嵌套）
            if (trimmed.startsWith(":::") && trimmed.length > 3) {
                val header = trimmed.removePrefix(":::").trim()
                val (innerLines, nextIndex) = collectContainerLines(lines, i)
                val containerBlock = parseCustomContainer(
                    header = header,
                    innerLines = innerLines,
                    usedAnchorIds = usedAnchorIds,
                )
                if (containerBlock != null) {
                    result += containerBlock
                }
                i = nextIndex
                continue
            }

            // 3. 围栏代码块（``` 或 ~~~；按 CommonMark 规范反引号围栏的 info 串不得再含反引号）
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                val fenceChar = trimmed[0]
                val fenceLen = trimmed.takeWhile { it == fenceChar }.length
                val info = trimmed.substring(fenceLen).trim()
                if (fenceLen >= 3 && !(fenceChar == '`' && info.contains('`'))) {
                    val codeLines = mutableListOf<String>()
                    i++
                    while (i < lines.size) {
                        val candidate = lines[i].trim()
                        if (candidate.startsWith(fenceChar.toString().repeat(fenceLen)) &&
                            candidate.trim(fenceChar).isBlank()
                        ) {
                            i++
                            break
                        }
                        codeLines += lines[i]
                        i++
                    }
                    result += buildFencedBlock(info, codeLines.joinToString("\n"))
                    continue
                }
            }

            // 4. 独立数学公式块 `$$...$$`
            if (trimmed.startsWith("$$")) {
                if (trimmed.length > 4 && trimmed.endsWith("$$")) {
                    val expr = trimmed.removePrefix("$$").removeSuffix("$$").trim()
                    result += MarkdownBlock.MathBlock(expr)
                    i++
                    continue
                }
                val mathLines = mutableListOf<String>()
                val firstRemainder = trimmed.removePrefix("$$").trim()
                if (firstRemainder.isNotEmpty()) mathLines += firstRemainder
                i++
                while (i < lines.size) {
                    val curr = lines[i].trim()
                    if (curr.endsWith("$$")) {
                        val before = curr.removeSuffix("$$").trim()
                        if (before.isNotEmpty()) mathLines += before
                        i++
                        break
                    }
                    mathLines += lines[i]
                    i++
                }
                result += MarkdownBlock.MathBlock(mathLines.joinToString("\n").trim())
                continue
            }

            // 5. 标题块 H1-H6
            val headingMatch = HEADING_REGEX.matchEntire(trimmed)
            if (headingMatch != null) {
                val level = headingMatch.groupValues[1].length
                val rawTitle = headingMatch.groupValues[2].trim()
                val plainTitle = cleanInlineTitle(rawTitle)
                val anchorId = if (!insideContainer && level in 2..4) {
                    val id = slugifyHeading(rawTitle, usedAnchorIds)
                    tocCollector?.add(
                        TocEntry(
                            id = id,
                            title = plainTitle,
                            level = level,
                            blockIndex = result.size,
                        ),
                    )
                    id
                } else {
                    null
                }
                result += MarkdownBlock.Heading(
                    level = level,
                    inlines = parseInlines(rawTitle),
                    plainText = plainTitle,
                    anchorId = anchorId,
                    insideContainer = insideContainer,
                )
                i++
                continue
            }

            // 6. 水平分割线
            if (THEMATIC_BREAK_REGEX.matches(trimmed)) {
                result += MarkdownBlock.ThematicBreak
                i++
                continue
            }

            // 7. 经典引用块 `>`
            if (trimmed.startsWith(">")) {
                val quoteLines = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    quoteLines += lines[i].trim().removePrefix(">").removePrefix(" ")
                    i++
                }
                val children = parseBlocks(quoteLines, insideContainer = true, usedAnchorIds = usedAnchorIds, tocCollector = null)
                result += MarkdownBlock.BlockQuote(children)
                continue
            }

            // 8. GFM 表格（当前行含 `|` 且下一行是合法对齐分隔行）
            if (trimmed.contains("|") && i + 1 < lines.size && TABLE_DIVIDER_REGEX.matches(lines[i + 1].trim())) {
                val headerCells = splitTableRow(trimmed)
                val alignCells = splitTableRow(lines[i + 1].trim()).map { parseTableAlign(it) }
                i += 2
                val bodyRows = mutableListOf<List<List<InlineNode>>>()
                while (i < lines.size) {
                    val rowTrimmed = lines[i].trim()
                    if (rowTrimmed.isEmpty() || !rowTrimmed.contains("|")) break
                    val cells = splitTableRow(rowTrimmed)
                    val padded = List(headerCells.size) { idx ->
                        parseInlines(cells.getOrElse(idx) { "" })
                    }
                    bodyRows += padded
                    i++
                }
                result += MarkdownBlock.Table(
                    headers = headerCells.map { parseInlines(it) },
                    alignments = List(headerCells.size) { idx -> alignCells.getOrElse(idx) { TableColumnAlign.LEFT } },
                    rows = bodyRows,
                )
                continue
            }

            // 9. 无序 / 有序 / 任务列表
            val unorderedMatch = UNORDERED_LIST_REGEX.matchEntire(line)
            val orderedMatch = ORDERED_LIST_REGEX.matchEntire(line)
            if (unorderedMatch != null || orderedMatch != null) {
                val isOrdered = orderedMatch != null
                val baseIndent = (unorderedMatch?.groupValues?.get(1) ?: orderedMatch!!.groupValues[1]).length
                val startNum = orderedMatch?.groupValues?.get(2)?.toIntOrNull() ?: 1
                val items = mutableListOf<MarkdownBlock.ListItem>()

                while (i < lines.size) {
                    val currLine = lines[i]
                    val uMatch = UNORDERED_LIST_REGEX.matchEntire(currLine)
                    val oMatch = ORDERED_LIST_REGEX.matchEntire(currLine)
                    val matchSameType = if (isOrdered) oMatch else uMatch
                    if (matchSameType == null) break
                    val indent = matchSameType.groupValues[1].length
                    if (indent != baseIndent) break

                    val rawContent = if (isOrdered) matchSameType.groupValues[3] else matchSameType.groupValues[2]
                    val taskMatch = TASK_PREFIX_REGEX.matchEntire(rawContent)
                    val checked = taskMatch?.let { it.groupValues[1].equals("x", ignoreCase = true) }
                    val itemText = taskMatch?.groupValues?.get(2) ?: rawContent

                    // 收集更深缩进的嵌套子列表或续行内容
                    val nestedLines = mutableListOf<String>()
                    i++
                    while (i < lines.size) {
                        val nextLine = lines[i]
                        if (nextLine.trim().isEmpty()) {
                            // 仅当下一非空行仍是更深缩进内容时继续收集
                            val peek = lines.drop(i + 1).firstOrNull { it.trim().isNotEmpty() }
                            val peekIndent = peek?.takeWhile { it == ' ' || it == '\t' }?.length ?: 0
                            if (peek != null && peekIndent > baseIndent) {
                                nestedLines += ""
                                i++
                                continue
                            }
                            break
                        }
                        val nextIndent = nextLine.takeWhile { it == ' ' || it == '\t' }.length
                        if (nextIndent > baseIndent) {
                            nestedLines += nextLine.drop((baseIndent + 2).coerceAtMost(nextIndent))
                            i++
                        } else {
                            break
                        }
                    }

                    val subBlocks = if (nestedLines.isNotEmpty()) {
                        parseBlocks(nestedLines, insideContainer = true, usedAnchorIds = usedAnchorIds, tocCollector = null)
                    } else {
                        emptyList()
                    }
                    items += MarkdownBlock.ListItem(
                        inlines = parseInlines(itemText),
                        checked = checked,
                        children = subBlocks,
                    )
                }
                result += MarkdownBlock.ListBlock(
                    ordered = isOrdered,
                    startNumber = startNum,
                    items = items,
                )
                continue
            }

            // 10. 独立整行图片块（渲染为全宽圆角大图，点击可缩放）
            val imgMatch = STANDALONE_IMAGE_REGEX.matchEntire(trimmed)
            if (imgMatch != null) {
                result += MarkdownBlock.ImageBlock(
                    url = imgMatch.groupValues[2].trim(),
                    alt = imgMatch.groupValues[1].trim(),
                )
                i++
                continue
            }

            // 11. 普通段落（合并连续非特殊文本行，兼容 markdown-it `breaks: true` 单换行保留）
            val paraLines = mutableListOf<String>()
            while (i < lines.size) {
                val curr = lines[i]
                val currTrimmed = curr.trim()
                if (currTrimmed.isEmpty() || isBlockStart(curr, lines.getOrNull(i + 1))) {
                    break
                }
                paraLines += curr
                i++
            }
            if (paraLines.isNotEmpty()) {
                val joined = paraLines.joinToString("\n")
                result += MarkdownBlock.Paragraph(parseInlines(joined))
            } else {
                // 兜底推进避免死循环
                result += MarkdownBlock.Paragraph(parseInlines(line))
                i++
            }
        }

        return result
    }

    /**
     * 判断当前行是否为特殊块级结构的起始行（用于终止前一段普通段落的合并）。
     */
    private fun isBlockStart(line: String, nextLine: String?): Boolean {
        val trimmed = line.trim()
        if (trimmed.startsWith(":::")) return true
        if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
            val fenceChar = trimmed[0]
            val fenceLen = trimmed.takeWhile { it == fenceChar }.length
            val info = trimmed.substring(fenceLen)
            if (fenceLen >= 3 && !(fenceChar == '`' && info.contains('`'))) return true
        }
        if (trimmed.startsWith("$$")) return true
        if (HEADING_REGEX.matches(trimmed)) return true
        if (THEMATIC_BREAK_REGEX.matches(trimmed)) return true
        if (trimmed.startsWith(">")) return true
        if (STANDALONE_IMAGE_REGEX.matches(trimmed)) return true
        if (UNORDERED_LIST_REGEX.matches(line) || ORDERED_LIST_REGEX.matches(line)) return true
        if (trimmed.contains("|") && nextLine != null && TABLE_DIVIDER_REGEX.matches(nextLine.trim())) return true
        return false
    }

    /**
     * 收集嵌套深度匹配的 `:::` 容器内部行，并返回容器结束后的下一行索引。
     *
     * @param lines      总文本行列表
     * @param startIndex 容器起始 `:::` 行下标
     * @return Pair(容器内部行列表, 闭合后的下一行索引)
     */
    private fun collectContainerLines(lines: List<String>, startIndex: Int): Pair<List<String>, Int> {
        val inner = mutableListOf<String>()
        var depth = 1
        var inFence = false
        var idx = startIndex + 1
        while (idx < lines.size) {
            val trimmed = lines[idx].trim()
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                inFence = !inFence
                inner += lines[idx]
                idx++
                continue
            }
            if (!inFence) {
                if (trimmed == ":::") {
                    depth--
                    if (depth == 0) {
                        return inner to (idx + 1)
                    }
                } else if (trimmed.startsWith(":::") && trimmed.length > 3) {
                    depth++
                }
            }
            inner += lines[idx]
            idx++
        }
        return inner to idx
    }

    /**
     * 解析各类知阁 `:::` 自定义容器（对齐容器、代码分组、卡片列表、V2 Callout 与经典预设）。
     *
     * @param header        `:::` 后的声明头文本
     * @param innerLines    容器内部原始文本行
     * @param usedAnchorIds 文档级锚点集合
     * @return 对应块级节点
     */
    private fun parseCustomContainer(
        header: String,
        innerLines: List<String>,
        usedAnchorIds: MutableSet<String>,
    ): MarkdownBlock? {
        val lowerHeader = header.lowercase(Locale.ROOT)

        // 1. 布局对齐容器
        when (lowerHeader) {
            "center" -> return MarkdownBlock.AlignContainer(
                TextAlignmentMode.CENTER,
                parseBlocks(innerLines, insideContainer = true, usedAnchorIds = usedAnchorIds, tocCollector = null),
            )
            "right" -> return MarkdownBlock.AlignContainer(
                TextAlignmentMode.RIGHT,
                parseBlocks(innerLines, insideContainer = true, usedAnchorIds = usedAnchorIds, tocCollector = null),
            )
            "left" -> return MarkdownBlock.AlignContainer(
                TextAlignmentMode.LEFT,
                parseBlocks(innerLines, insideContainer = true, usedAnchorIds = usedAnchorIds, tocCollector = null),
            )
            "justify" -> return MarkdownBlock.AlignContainer(
                TextAlignmentMode.JUSTIFY,
                parseBlocks(innerLines, insideContainer = true, usedAnchorIds = usedAnchorIds, tocCollector = null),
            )
        }

        // 2. 多标签代码分组 `::: code-group`
        if (lowerHeader == "code-group") {
            val innerBlocks = parseBlocks(innerLines, insideContainer = true, usedAnchorIds = usedAnchorIds, tocCollector = null)
            val tabs = innerBlocks.filterIsInstance<MarkdownBlock.CodeBlock>()
            return if (tabs.isNotEmpty()) MarkdownBlock.CodeGroup(tabs) else null
        }

        // 3. 普通卡片列表 `::: cardList`
        if (lowerHeader == "cardlist" || lowerHeader.startsWith("cardlist ")) {
            val items = parseCardListYaml(innerLines)
            return if (items.isNotEmpty()) MarkdownBlock.CardList(items) else null
        }

        // 4. 图文卡片列表 `::: cardImgList`
        if (lowerHeader == "cardimglist" || lowerHeader.startsWith("cardimglist ")) {
            val items = parseCardImgListYaml(innerLines)
            return if (items.isNotEmpty()) MarkdownBlock.CardImgList(items) else null
        }

        // 5. 经典与 V2 Callout 容器
        val spec = parseCalloutHeader(header)
        val children = parseBlocks(innerLines, insideContainer = true, usedAnchorIds = usedAnchorIds, tocCollector = null)
        return MarkdownBlock.Callout(
            preset = spec.preset,
            colorToken = spec.colorToken,
            iconToken = spec.iconToken,
            title = spec.title,
            hideTitle = spec.hideTitle,
            collapsible = spec.preset == "details",
            children = children,
        )
    }

    private data class CalloutHeaderSpec(
        val preset: String,
        val colorToken: String,
        val iconToken: String?,
        val title: String,
        val hideTitle: Boolean,
    )

    /**
     * 解析知阁全部 5 种 Callout 头部语法形式（预设、预设+图标、预设+选项、颜色+位置参数、选项前置）。
     *
     * @param rawHeader `:::` 之后的声明头
     * @return 解析后的 [CalloutHeaderSpec]
     */
    private fun parseCalloutHeader(rawHeader: String): CalloutHeaderSpec {
        var rest = rawHeader.trim()
        var optsColor: String? = null
        var optsIcon: String? = null
        var optsTitle: String? = null
        var optsNoTitle = false

        // 提取前置或末尾的 `{key=val,...}` 选项块
        val leadingOpt = CALLOUT_LEADING_OPT_REGEX.matchEntire(rest)
        val trailingOpt = if (leadingOpt == null) CALLOUT_TRAILING_OPT_REGEX.matchEntire(rest) else null

        val optText = when {
            leadingOpt != null -> {
                rest = leadingOpt.groupValues[2].trim()
                leadingOpt.groupValues[1]
            }
            trailingOpt != null -> {
                rest = trailingOpt.groupValues[1].trim()
                trailingOpt.groupValues[2]
            }
            else -> null
        }

        if (optText != null) {
            val optPairs = parseCalloutOptions(optText)
            optsColor = optPairs["color"]
            optsIcon = optPairs["icon"]
            optsTitle = optPairs["title"]
            optsNoTitle = optPairs["notitle"]?.let { !it.equals("false", ignoreCase = true) } ?: false
        }

        var preset = "custom"
        var colorToken = optsColor ?: "blue"
        var iconToken: String? = optsIcon
        var title = optsTitle.orEmpty()

        if (rest.isNotEmpty()) {
            val firstToken = rest.substringBefore(' ').trim()
            val afterFirst = rest.substringAfter(' ', "").trim()
            val lowerFirst = firstToken.lowercase(Locale.ROOT)

            when {
                lowerFirst in PRESET_DEFAULTS -> {
                    preset = lowerFirst
                    val (defTitle, defColor, defIcon) = PRESET_DEFAULTS.getValue(lowerFirst)
                    colorToken = optsColor ?: defColor
                    iconToken = optsIcon ?: defIcon
                    val (parsedIcon, parsedTitle) = splitOptionalIconAndTitle(afterFirst)
                    if (optsIcon == null && parsedIcon != null) iconToken = parsedIcon
                    title = optsTitle ?: parsedTitle.ifEmpty { defTitle }
                }
                lowerFirst in NAMED_COLORS || HEX_COLOR_REGEX.matches(firstToken) -> {
                    colorToken = optsColor ?: firstToken
                    val (parsedIcon, parsedTitle) = splitOptionalIconAndTitle(afterFirst)
                    if (optsIcon == null && parsedIcon != null) iconToken = parsedIcon
                    title = optsTitle ?: parsedTitle
                }
                else -> {
                    val (parsedIcon, parsedTitle) = splitOptionalIconAndTitle(rest)
                    if (optsIcon == null && parsedIcon != null) iconToken = parsedIcon
                    title = optsTitle ?: parsedTitle
                }
            }
        }

        val hideTitle = optsNoTitle || (title.isBlank() && preset == "custom")
        return CalloutHeaderSpec(
            preset = preset,
            colorToken = colorToken,
            iconToken = iconToken,
            title = title,
            hideTitle = hideTitle,
        )
    }

    /**
     * 解析 Callout `{color=blue,icon=flag,title="自定义",notitle}` 选项键值对。
     */
    private fun parseCalloutOptions(optText: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        for (m in CALLOUT_TOKEN_REGEX.findAll(optText)) {
            val key = m.groupValues[1].lowercase(Locale.ROOT)
            val value = m.groupValues[2].ifEmpty {
                m.groupValues[3].ifEmpty { m.groupValues[4].ifEmpty { "true" } }
            }
            map[key] = value
        }
        return map
    }

    /**
     * 从 Callout 剩余文本中拆出可选的首个内置图标/Emoji 与后续标题；若以引号开头则视为纯标题。
     */
    private fun splitOptionalIconAndTitle(text: String): Pair<String?, String> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null to ""
        if (trimmed.startsWith("\"") || trimmed.startsWith("'")) {
            return null to trimmed.trim('"', '\'')
        }
        val first = trimmed.substringBefore(' ').trim()
        val tail = trimmed.substringAfter(' ', "").trim()
        val lower = first.lowercase(Locale.ROOT)
        return if (lower in BUILTIN_ICONS || isSingleEmojiToken(first)) {
            first to tail
        } else {
            null to trimmed
        }
    }

    /**
     * 判断短令牌是否为 Unicode Emoji 图标。
     */
    private fun isSingleEmojiToken(token: String): Boolean {
        if (token.isEmpty() || token.length > 8) return false
        val cp = token.codePointAt(0)
        return cp in 0x1F300..0x1FAFF || cp in 0x2600..0x27BF || cp in 0x2300..0x23FF
    }

    /**
     * 根据围栏信息串构造 [MarkdownBlock.CodeBlock]、[MarkdownBlock.Mermaid] 或 [MarkdownBlock.VideoCard]。
     *
     * 支持语法：`` ```java{1,3-5} [Demo.java] ``、`` ```ts [app.ts] {2} ``、`` ```mermaid ``。
     */
    private fun buildFencedBlock(info: String, code: String): MarkdownBlock {
        val trimmedInfo = info.trim()
        val lowerInfo = trimmedInfo.lowercase(Locale.ROOT)
        if (lowerInfo == "mermaid") {
            return MarkdownBlock.Mermaid(code.trim())
        }
        if (lowerInfo == "zhige-video") {
            return MarkdownBlock.VideoCard(code.trim())
        }

        // 提取 [文件名标签]
        val labelMatch = FENCE_LABEL_REGEX.find(trimmedInfo)
        val label = labelMatch?.groupValues?.get(1)?.trim()

        // 提取 {1,3-5} 高亮行集合
        val highlightMatch = FENCE_HIGHLIGHT_REGEX.find(trimmedInfo)
        val highlightLines = highlightMatch?.let { parseHighlightLines(it.groupValues[1]) } ?: emptySet()

        // 提取语言标识
        val lang = trimmedInfo
            .replace(FENCE_STRIP_BRACKET_REGEX, " ")
            .replace(FENCE_STRIP_BRACE_REGEX, " ")
            .trim()
            .substringBefore(' ')
            .lowercase(Locale.ROOT)

        return MarkdownBlock.CodeBlock(
            language = lang,
            label = label,
            code = code,
            highlightLines = highlightLines,
        )
    }

    /**
     * 解析代码行高亮表达式（如 `1,3-5,8`）为 1-indexed 行号集合。
     */
    private fun parseHighlightLines(expr: String): Set<Int> {
        val result = mutableSetOf<Int>()
        for (part in expr.split(',')) {
            val token = part.trim()
            if (token.isEmpty()) continue
            if ('-' in token) {
                val bounds = token.split('-')
                val start = bounds.getOrNull(0)?.trim()?.toIntOrNull()
                val end = bounds.getOrNull(1)?.trim()?.toIntOrNull()
                if (start != null && end != null && start <= end) {
                    for (n in start..end.coerceAtMost(start + 500)) result += n
                }
            } else {
                token.toIntOrNull()?.let { result += it }
            }
        }
        return result
    }

    /**
     * 解析 `::: cardList` 容器内的轻量 YAML 条目列表。
     */
    private fun parseCardListYaml(lines: List<String>): List<CardListItem> {
        val maps = parseSimpleYamlObjectList(lines)
        return maps.map { m ->
            CardListItem(
                name = m["name"].orEmpty(),
                desc = m["desc"].orEmpty(),
                avatar = m["avatar"].orEmpty(),
                link = m["link"].orEmpty(),
                bgColor = m["bgcolor"].orEmpty(),
                textColor = m["textcolor"].orEmpty(),
            )
        }.filter { it.name.isNotBlank() || it.desc.isNotBlank() }
    }

    /**
     * 解析 `::: cardImgList` 容器内的轻量 YAML 图文卡片列表。
     */
    private fun parseCardImgListYaml(lines: List<String>): List<CardImgListItem> {
        val maps = parseSimpleYamlObjectList(lines)
        return maps.map { m ->
            CardImgListItem(
                img = m["img"].orEmpty(),
                link = m["link"].orEmpty(),
                name = m["name"].orEmpty(),
                desc = m["desc"].orEmpty(),
                author = m["author"].orEmpty(),
                avatar = m["avatar"].orEmpty(),
            )
        }.filter { it.name.isNotBlank() || it.img.isNotBlank() }
    }

    /**
     * 解析卡片容器内部常见的 `- key: value` YAML 列表结构（支持包裹在 ```` ```yaml ```` 内或直接书写）。
     */
    private fun parseSimpleYamlObjectList(lines: List<String>): List<Map<String, String>> {
        val items = mutableListOf<MutableMap<String, String>>()
        var current: MutableMap<String, String>? = null
        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("```") || trimmed.startsWith("#")) continue
            val isNewItem = trimmed.startsWith("- ")
            val kvText = if (isNewItem) trimmed.removePrefix("- ").trim() else trimmed
            val colonIdx = kvText.indexOf(':')
            if (colonIdx <= 0) continue
            val key = kvText.substring(0, colonIdx).trim().lowercase(Locale.ROOT)
            val value = kvText.substring(colonIdx + 1).trim().trim('"', '\'')
            if (isNewItem || current == null) {
                current = mutableMapOf()
                items += current
            }
            current[key] = value
        }
        return items
    }

    /**
     * 拆分单行 GFM 表格单元格。
     */
    private fun splitTableRow(line: String): List<String> {
        val core = line.trim().removePrefix("|").removeSuffix("|")
        return core.split(TABLE_CELL_SPLIT_REGEX).map { it.replace("\\|", "|").trim() }
    }

    /**
     * 解析表格分隔行单列对齐方式。
     */
    private fun parseTableAlign(token: String): TableColumnAlign {
        val t = token.trim()
        val left = t.startsWith(":")
        val right = t.endsWith(":")
        return when {
            left && right -> TableColumnAlign.CENTER
            right -> TableColumnAlign.RIGHT
            else -> TableColumnAlign.LEFT
        }
    }

    /**
     * 解析单段文本中的行内富文本元素（代码、公式、加粗、斜体、删除线、高亮、彩色、链接、图片、换行）。
     *
     * @param input 行内 Markdown 文本
     * @return 解析后的 [InlineNode] 列表
     */
    fun parseInlines(input: String): List<InlineNode> {
        val nodes = mutableListOf<InlineNode>()
        val textBuf = StringBuilder()

        fun flushText() {
            if (textBuf.isNotEmpty()) {
                nodes += InlineNode.Text(textBuf.toString())
                textBuf.clear()
            }
        }

        var i = 0
        val n = input.length
        while (i < n) {
            val ch = input[i]

            // 1. 换行符
            if (ch == '\n') {
                flushText()
                nodes += InlineNode.LineBreak
                i++
                continue
            }

            // 2. 反斜杠转义
            if (ch == '\\' && i + 1 < n && input[i + 1] in "\\`*_{}[]()#+-.!$|~=") {
                textBuf.append(input[i + 1])
                i += 2
                continue
            }

            // 3. 行内代码 `code`（支持多反引号定界，如 ``a ` b``）
            if (ch == '`') {
                var tickLen = 1
                while (i + tickLen < n && input[i + tickLen] == '`') tickLen++
                val closing = findClosingBackticks(input, i + tickLen, tickLen)
                if (closing >= 0) {
                    flushText()
                    val rawCode = input.substring(i + tickLen, closing)
                    val trimmedCode = if (rawCode.length >= 2 && rawCode.startsWith(' ') && rawCode.endsWith(' ') && rawCode.isNotBlank()) {
                        rawCode.substring(1, rawCode.length - 1)
                    } else {
                        rawCode
                    }
                    nodes += InlineNode.Code(trimmedCode)
                    i = closing + tickLen
                    continue
                }
            }

            // 4. 彩色文字标记 `{{color:#hex|text}}`
            if (input.startsWith("{{color:", i)) {
                val pipeIdx = input.indexOf('|', i + 8)
                val closeIdx = if (pipeIdx > 0) input.indexOf("}}", pipeIdx + 1) else -1
                if (pipeIdx > i + 8 && closeIdx > pipeIdx) {
                    flushText()
                    val colorVal = input.substring(i + 8, pipeIdx).trim()
                    val inner = input.substring(pipeIdx + 1, closeIdx)
                    nodes += InlineNode.Colored(colorVal, parseInlines(inner))
                    i = closeIdx + 2
                    continue
                }
            }

            // 5. 行内数学公式 `$...$`（跳过诸如 `$100` 等金额写法）
            if (ch == '$' && (i + 1 < n && input[i + 1] != '$') && (i == 0 || input[i - 1] != '$')) {
                val end = findClosingInlineMath(input, i + 1)
                if (end > i + 1) {
                    val expr = input.substring(i + 1, end)
                    if (isLikelyMathExpression(expr)) {
                        flushText()
                        nodes += InlineNode.InlineMath(expr.trim())
                        i = end + 1
                        continue
                    }
                }
            }

            // 6. 行内图片 `![alt](url)`
            if (ch == '!' && i + 1 < n && input[i + 1] == '[') {
                val closeBracket = findMatchingBracket(input, i + 1)
                if (closeBracket > i + 1 && closeBracket + 1 < n && input[closeBracket + 1] == '(') {
                    val closeParen = findMatchingParen(input, closeBracket + 1)
                    if (closeParen > closeBracket + 2) {
                        flushText()
                        val alt = input.substring(i + 2, closeBracket)
                        val url = extractLinkDestination(input.substring(closeBracket + 2, closeParen))
                        nodes += InlineNode.InlineImage(url = url, alt = alt)
                        i = closeParen + 1
                        continue
                    }
                }
            }

            // 7. 链接 `[label](url)`（支持嵌套图片徽章与含括号 URL）
            if (ch == '[') {
                val closeBracket = findMatchingBracket(input, i)
                if (closeBracket > i && closeBracket + 1 < n && input[closeBracket + 1] == '(') {
                    val closeParen = findMatchingParen(input, closeBracket + 1)
                    if (closeParen > closeBracket + 2) {
                        flushText()
                        val label = input.substring(i + 1, closeBracket)
                        val url = extractLinkDestination(input.substring(closeBracket + 2, closeParen))
                        nodes += InlineNode.Link(url = url, children = parseInlines(label))
                        i = closeParen + 1
                        continue
                    }
                }
            }

            // 8. 粗斜体 `***...***` 与粗体 `**...**` / `__...__`
            if (input.startsWith("***", i)) {
                val end = input.indexOf("***", i + 3)
                if (end > i + 3) {
                    flushText()
                    nodes += InlineNode.Bold(listOf(InlineNode.Italic(parseInlines(input.substring(i + 3, end)))))
                    i = end + 3
                    continue
                }
            }
            if (input.startsWith("**", i) || (input.startsWith("__", i) && (i == 0 || !input[i - 1].isLetterOrDigit()))) {
                val delim = input.substring(i, i + 2)
                val end = input.indexOf(delim, i + 2)
                if (end > i + 2) {
                    flushText()
                    nodes += InlineNode.Bold(parseInlines(input.substring(i + 2, end)))
                    i = end + 2
                    continue
                }
            }

            // 9. 荧光高亮 `==...==`（避免误伤 `===` 运算符）
            if (input.startsWith("==", i) && (i + 2 >= n || input[i + 2] != '=')) {
                val end = input.indexOf("==", i + 2)
                if (end > i + 2) {
                    flushText()
                    nodes += InlineNode.Highlight(parseInlines(input.substring(i + 2, end)))
                    i = end + 2
                    continue
                }
            }

            // 10. 删除线 `~~...~~`
            if (input.startsWith("~~", i)) {
                val end = input.indexOf("~~", i + 2)
                if (end > i + 2) {
                    flushText()
                    nodes += InlineNode.Strikethrough(parseInlines(input.substring(i + 2, end)))
                    i = end + 2
                    continue
                }
            }

            // 11. 斜体 `*...*`
            if (ch == '*' && (i + 1 < n && input[i + 1] != ' ' && input[i + 1] != '*')) {
                val end = input.indexOf('*', i + 1)
                if (end > i + 1 && input[end - 1] != ' ') {
                    flushText()
                    nodes += InlineNode.Italic(parseInlines(input.substring(i + 1, end)))
                    i = end + 1
                    continue
                }
            }

            // 12. 自动识别裸露 HTTP(S) 链接（遇到中文全角标点或非 ASCII 字符即截止）
            if ((input.startsWith("https://", i) || input.startsWith("http://", i))) {
                var end = i
                while (end < n) {
                    val c = input[end]
                    if (c.isWhitespace() || c in "()<>\"'" || c.code > 127) break
                    end++
                }
                val url = input.substring(i, end).trimEnd('.', ',', ';', ':', '!', '?', ')', ']')
                if (url.length > 8) {
                    flushText()
                    nodes += InlineNode.Link(url = url, children = listOf(InlineNode.Text(url)))
                    i += url.length
                    continue
                }
            }

            textBuf.append(ch)
            i++
        }

        flushText()
        return nodes
    }

    /**
     * 在同一行内查找行内数学公式的闭合 `$` 位置。
     */
    private fun findClosingInlineMath(input: String, start: Int): Int {
        var idx = start
        while (idx < input.length) {
            val c = input[idx]
            if (c == '\n') return -1
            if (c == '\\') {
                idx += 2
                continue
            }
            if (c == '$') return idx
            idx++
        }
        return -1
    }

    /**
     * 查找与指定长度反引号精确匹配的闭合位置。
     */
    private fun findClosingBackticks(input: String, start: Int, tickLen: Int): Int {
        var idx = start
        val n = input.length
        while (idx < n) {
            if (input[idx] == '`') {
                var count = 0
                while (idx + count < n && input[idx + count] == '`') count++
                if (count == tickLen) return idx
                idx += count
            } else {
                idx++
            }
        }
        return -1
    }

    /**
     * 查找与 `openIndex` 处 `[` 平衡匹配的闭合 `]` 位置（支持链接内嵌套图片语法 `[![alt](img)](url)`）。
     */
    private fun findMatchingBracket(input: String, openIndex: Int): Int {
        var depth = 0
        var idx = openIndex
        val n = input.length
        while (idx < n) {
            val c = input[idx]
            if (c == '\\') {
                idx += 2
                continue
            }
            if (c == '[') {
                depth++
            } else if (c == ']') {
                depth--
                if (depth == 0) return idx
            }
            idx++
        }
        return -1
    }

    /**
     * 查找与 `openIndex` 处 `(` 平衡匹配的闭合 `)` 位置（兼容含成对括号的 URL）。
     */
    private fun findMatchingParen(input: String, openIndex: Int): Int {
        var depth = 0
        var idx = openIndex
        val n = input.length
        while (idx < n) {
            val c = input[idx]
            if (c == '\\') {
                idx += 2
                continue
            }
            if (c == '(') {
                depth++
            } else if (c == ')') {
                depth--
                if (depth == 0) return idx
            }
            idx++
        }
        return -1
    }

    /**
     * 从 Markdown 链接括号内容中提取干净的目标 URL（支持 `<url>` 尖括号与可选标题）。
     */
    private fun extractLinkDestination(rawInner: String): String {
        val trimmed = rawInner.trim()
        if (trimmed.startsWith('<')) {
            val endAngle = trimmed.indexOf('>')
            if (endAngle > 1) return trimmed.substring(1, endAngle).trim()
        }
        return trimmed.substringBefore(' ').trim()
    }

    /**
     * 过滤掉纯金额（如 `$100`、`$9.99`）或前后带空格的普通美元符，仅将有效公式交给数学节点。
     */
    private fun isLikelyMathExpression(expr: String): Boolean {
        if (expr.isBlank()) return false
        if (expr.startsWith(" ") || expr.endsWith(" ")) return false
        if (PURE_NUMBER_REGEX.matches(expr)) return false
        return true
    }
}
