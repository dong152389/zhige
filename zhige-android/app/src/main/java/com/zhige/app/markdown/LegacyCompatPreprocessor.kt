package com.zhige.app.markdown

/**
 * Typora 与历史迁移文章 HTML 兼容预处理器，1:1 对齐 Web 端 `zhige-ui/src/markdown/legacy-compat.ts`。
 *
 * 在不破坏代码块的前提下，将历史文章中常见的 `<figure>`、`<img>`、`<video>`、`<font>`、
 * `<span style="color:...">`、`<span class="orange">`、`<mark>`、`<table>`、`::: notes`
 * 及旧站内链接 `/pages/<6位id>/` 规范化为知阁原生解析器可识别的语法。
 */
object LegacyCompatPreprocessor {

    private val LEGACY_NOTES_REGEX = Regex("(?m)^([ \\t]*:::[ \\t]*)notes(\\b.*)$")
    private val LEGACY_PAGE_LINK_REGEX = Regex("""/pages/([0-9a-zA-Z]{6})/?""")
    private val INLINE_CODE_REGEX = Regex("`[^`\\n]+`")
    private val HTML_COMMENT_REGEX = Regex("<!--[\\s\\S]*?-->")
    private val STYLE_TAG_REGEX = Regex("(?is)<style\\b[^>]*>[\\s\\S]*?</style>")

    private val FIGURE_REGEX = Regex("(?is)<figure\\b[^>]*>([\\s\\S]*?)</figure>")
    private val IMG_TAG_REGEX = Regex("(?is)<img\\b([^>]*)/?>")
    private val VIDEO_TAG_REGEX = Regex("(?is)<video\\b([^>]*)>([\\s\\S]*?)</video>")
    private val SOURCE_TAG_REGEX = Regex("(?is)<source\\b([^>]*)/?>")
    private val FIGCAPTION_REGEX = Regex("(?is)<figcaption\\b[^>]*>([\\s\\S]*?)</figcaption>")

    private val FONT_COLOR_REGEX = Regex("(?is)<font\\b[^>]*color=[\"']?([^\"'\\s>]+)[\"']?[^>]*>([\\s\\S]*?)</font>")
    private val SPAN_ORANGE_REGEX = Regex("(?is)<span\\b[^>]*class=[\"'][^\"']*\\borange\\b[^\"']*[\"'][^>]*>([\\s\\S]*?)</span>")
    private val SPAN_COLOR_REGEX = Regex("(?is)<span\\b[^>]*style=[\"'][^\"']*color\\s*:\\s*([^;\"']+)[^\"']*[\"'][^>]*>([\\s\\S]*?)</span>")
    private val SPAN_BOLD_REGEX = Regex("(?is)<span\\b[^>]*style=[\"'][^\"']*font-weight\\s*:\\s*(bold|[6-9]00)[^\"']*[\"'][^>]*>([\\s\\S]*?)</span>")
    private val MARK_REGEX = Regex("(?is)<mark\\b[^>]*>([\\s\\S]*?)</mark>")
    private val STRONG_REGEX = Regex("(?is)<(?:strong|b)\\b[^>]*>([\\s\\S]*?)</(?:strong|b)>")
    private val EM_REGEX = Regex("(?is)<(?:em|i)\\b[^>]*>([\\s\\S]*?)</(?:em|i)>")
    private val DEL_REGEX = Regex("(?is)<(?:del|s)\\b[^>]*>([\\s\\S]*?)</(?:del|s)>")
    private val CODE_TAG_REGEX = Regex("(?is)<code\\b[^>]*>([\\s\\S]*?)</code>")
    private val LINK_TAG_REGEX = Regex("(?is)<a\\b[^>]*href=[\"']([^\"']+)[\"'][^>]*>([\\s\\S]*?)</a>")
    private val HEADING_TAG_REGEX = Regex("(?is)<h([1-6])\\b[^>]*>([\\s\\S]*?)</h\\1>")
    private val BLOCKQUOTE_TAG_REGEX = Regex("(?is)<blockquote\\b[^>]*>([\\s\\S]*?)</blockquote>")
    private val LIST_TAG_REGEX = Regex("(?is)<(ul|ol)\\b[^>]*>([\\s\\S]*?)</\\1>")
    private val LI_TAG_REGEX = Regex("(?is)<li\\b[^>]*>([\\s\\S]*?)</li>")
    private val TABLE_TAG_REGEX = Regex("(?is)<table\\b[^>]*>([\\s\\S]*?)</table>")
    private val TR_TAG_REGEX = Regex("(?is)<tr\\b[^>]*>([\\s\\S]*?)</tr>")
    private val CELL_TAG_REGEX = Regex("(?is)<t[hd]\\b[^>]*>([\\s\\S]*?)</t[hd]>")
    private val BR_TAG_REGEX = Regex("(?i)<br\\s*/?>")
    private val P_DIV_OPEN_REGEX = Regex("(?i)<(?:p|div)\\b[^>]*>")
    private val P_DIV_CLOSE_REGEX = Regex("(?i)</(?:p|div)>")

    /**
     * 对原始 Markdown 文本执行遗留 HTML 与语法别名预处理，同时严格保护围栏代码块内部原样不变。
     *
     * @param raw 原始 Markdown 正文
     * @return 规范化后的 Markdown 正文
     */
    fun preprocess(raw: String): String {
        if (raw.isEmpty()) return raw
        val normalizedNewlines = raw.replace("\r\n", "\n").replace('\r', '\n')

        // 采用 O(N) 线性逐行扫描保护围栏代码块，彻底规避 Android ART 正则回溯导致长文章 StackOverflowError
        val (maskedText, fencedBlocks) = maskFencedCodeBlocks(normalizedNewlines)
        var text = maskedText

        // 保护行内代码片段，避免诸如 `List<String>`、`<code>x</code>` 被遗留 HTML 兼容规则误改写
        val inlineCodes = mutableListOf<String>()
        if (text.contains('`')) {
            text = INLINE_CODE_REGEX.replace(text) { m ->
                val idx = inlineCodes.size
                inlineCodes += m.value
                "\u0000ZG_IC_${idx}\u0000"
            }
        }

        // 别名与旧站内路径规范化
        text = LEGACY_NOTES_REGEX.replace(text, "$1note$2")
        if (text.contains("/pages/")) {
            text = LEGACY_PAGE_LINK_REGEX.replace(text, "/notes/$1")
        }

        // 仅当文章实际包含 HTML 标签时才触发遗留 HTML 兼容转换，降低长文开销并杜绝回溯风险
        if (text.contains('<')) {
            // 清理 HTML 注释与 <style> 样式块，对齐 Web 端 legacy-compat.ts
            if (text.contains("<!--")) {
                text = runSafeReplace(text) { HTML_COMMENT_REGEX.replace(it, "") }
            }
            if (text.contains("<style", ignoreCase = true)) {
                text = runSafeReplace(text) { STYLE_TAG_REGEX.replace(it, "") }
            }
            // <video> 标签转为知阁原生视频卡片围栏块
            if (text.contains("<video", ignoreCase = true)) {
                text = runSafeReplace(text) {
                    VIDEO_TAG_REGEX.replace(it) { match ->
                        val attrs = match.groupValues[1]
                        val inner = match.groupValues[2]
                        val src = extractAttr(attrs, "src")
                            ?: SOURCE_TAG_REGEX.find(inner)?.let { s -> extractAttr(s.groupValues[1], "src") }
                            ?: ""
                        if (src.isBlank()) "" else "\n\n```zhige-video\n${src.trim()}\n```\n\n"
                    }
                }
            }

            // <figure> 与 <img> 转换
            if (text.contains("<figure", ignoreCase = true)) {
                text = runSafeReplace(text) {
                    FIGURE_REGEX.replace(it) { match ->
                        val inner = match.groupValues[1]
                        val imgMatch = IMG_TAG_REGEX.find(inner)
                        val src = imgMatch?.let { m -> extractAttr(m.groupValues[1], "src") }.orEmpty()
                        val alt = imgMatch?.let { m -> extractAttr(m.groupValues[1], "alt") }.orEmpty()
                        val caption = FIGCAPTION_REGEX.find(inner)?.groupValues?.get(1)
                            ?.let(::stripHtmlTags)?.trim().orEmpty()
                        val label = caption.ifEmpty { alt }
                        if (src.isBlank()) "" else "\n\n![$label]($src)\n\n"
                    }
                }
            }
            if (text.contains("<img", ignoreCase = true)) {
                text = runSafeReplace(text) {
                    IMG_TAG_REGEX.replace(it) { match ->
                        val attrs = match.groupValues[1]
                        val src = extractAttr(attrs, "src").orEmpty()
                        val alt = extractAttr(attrs, "alt").orEmpty()
                        if (src.isBlank()) "" else "![$alt]($src)"
                    }
                }
            }

            // HTML 表格转换为 GFM 表格
            if (text.contains("<table", ignoreCase = true)) {
                text = runSafeReplace(text) {
                    TABLE_TAG_REGEX.replace(it) { match ->
                        convertHtmlTable(match.groupValues[1])
                    }
                }
            }

            // HTML 标题、引用、列表转换
            if (text.contains("<h", ignoreCase = true)) {
                text = runSafeReplace(text) {
                    HEADING_TAG_REGEX.replace(it) { match ->
                        val level = match.groupValues[1].toIntOrNull()?.coerceIn(1, 6) ?: 2
                        val inner = stripHtmlTags(match.groupValues[2]).trim()
                        "\n\n${"#".repeat(level)} $inner\n\n"
                    }
                }
            }
            if (text.contains("<blockquote", ignoreCase = true)) {
                text = runSafeReplace(text) {
                    BLOCKQUOTE_TAG_REGEX.replace(it) { match ->
                        val lines = match.groupValues[1].trim().lines()
                        "\n\n" + lines.joinToString("\n") { l -> "> ${l.trim()}" } + "\n\n"
                    }
                }
            }
            if (text.contains("<ul", ignoreCase = true) || text.contains("<ol", ignoreCase = true)) {
                text = runSafeReplace(text) {
                    LIST_TAG_REGEX.replace(it) { match ->
                        val ordered = match.groupValues[1].equals("ol", ignoreCase = true)
                        val items = LI_TAG_REGEX.findAll(match.groupValues[2]).mapIndexed { idx, li ->
                            val prefix = if (ordered) "${idx + 1}. " else "- "
                            prefix + li.groupValues[1].trim()
                        }.toList()
                        if (items.isEmpty()) "" else "\n\n${items.joinToString("\n")}\n\n"
                    }
                }
            }

            // 行内样式与彩色文字兼容（内部自定义标记 `{{color:颜色|内容}}` 与 `==高亮==`）
            if (text.contains("<font", ignoreCase = true)) {
                text = runSafeReplace(text) {
                    FONT_COLOR_REGEX.replace(it) { m ->
                        "{{color:${m.groupValues[1].trim()}|${m.groupValues[2]}}}"
                    }
                }
            }
            if (text.contains("<span", ignoreCase = true)) {
                text = runSafeReplace(text) {
                    SPAN_ORANGE_REGEX.replace(it) { m ->
                        "{{color:#e6a23c|${m.groupValues[1]}}}"
                    }
                }
                text = runSafeReplace(text) {
                    SPAN_COLOR_REGEX.replace(it) { m ->
                        "{{color:${m.groupValues[1].trim()}|${m.groupValues[2]}}}"
                    }
                }
                text = runSafeReplace(text) { SPAN_BOLD_REGEX.replace(it, "**$2**") }
            }
            if (text.contains("<mark", ignoreCase = true)) {
                text = runSafeReplace(text) { MARK_REGEX.replace(it, "==$1==") }
            }
            text = runSafeReplace(text) { STRONG_REGEX.replace(it, "**$1**") }
            text = runSafeReplace(text) { EM_REGEX.replace(it, "*$1*") }
            text = runSafeReplace(text) { DEL_REGEX.replace(it, "~~$1~~") }
            text = runSafeReplace(text) { CODE_TAG_REGEX.replace(it, "`$1`") }
            if (text.contains("<a", ignoreCase = true)) {
                text = runSafeReplace(text) {
                    LINK_TAG_REGEX.replace(it) { m ->
                        val href = LEGACY_PAGE_LINK_REGEX.replace(m.groupValues[1].trim(), "/notes/$1")
                        "[${m.groupValues[2]}]($href)"
                    }
                }
            }

            // 换行与段落标签
            text = BR_TAG_REGEX.replace(text, "  \n")
            text = P_DIV_OPEN_REGEX.replace(text, "\n")
            text = P_DIV_CLOSE_REGEX.replace(text, "\n")
        }

        // 还原行内代码与围栏代码块
        for (i in inlineCodes.indices) {
            text = text.replace("\u0000ZG_IC_${i}\u0000", inlineCodes[i])
        }
        for (i in fencedBlocks.indices) {
            text = text.replace("\u0000ZG_FENCE_${i}\u0000", fencedBlocks[i])
        }
        return text
    }

    /**
     * 线性逐行提取所有 ``` 或 ~~~ 围栏代码块并替换为占位符，时间复杂度 O(N) 且零正则递归栈消耗。
     */
    private fun maskFencedCodeBlocks(source: String): Pair<String, List<String>> {
        val lines = source.split('\n')
        val out = StringBuilder(source.length)
        val blocks = mutableListOf<String>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trimStart()
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                val fenceChar = trimmed[0]
                val fenceLen = trimmed.takeWhile { it == fenceChar }.length
                val info = trimmed.substring(fenceLen)
                if (fenceLen >= 3 && !(fenceChar == '`' && info.contains('`'))) {
                    val blockBuf = StringBuilder(line)
                    var j = i + 1
                    var closed = false
                    while (j < lines.size) {
                        val nextLine = lines[j]
                        blockBuf.append('\n').append(nextLine)
                        val nextTrimmed = nextLine.trim()
                        if (nextTrimmed.startsWith(fenceChar.toString().repeat(fenceLen)) &&
                            nextTrimmed.trim(fenceChar).isBlank()
                        ) {
                            closed = true
                            j++
                            break
                        }
                        j++
                    }
                    if (closed) {
                        val idx = blocks.size
                        blocks += blockBuf.toString()
                        if (out.isNotEmpty()) out.append('\n')
                        out.append("\u0000ZG_FENCE_${idx}\u0000")
                        i = j
                        continue
                    }
                }
            }
            if (out.isNotEmpty()) out.append('\n')
            out.append(line)
            i++
        }
        return out.toString() to blocks
    }

    /**
     * 安全执行单步正则替换，防止极端畸形 HTML 导致 ART 正则栈溢出。
     */
    private inline fun runSafeReplace(input: String, transform: (String) -> String): String {
        return try {
            transform(input)
        } catch (_: Throwable) {
            input
        }
    }

    /**
     * 从 HTML 属性串中提取指定属性名的值。
     *
     * @param attrs    HTML 标签属性串
     * @param attrName 目标属性名（不区分大小写）
     * @return 属性值或 `null`
     */
    private fun extractAttr(attrs: String, attrName: String): String? {
        val regex = Regex("""(?is)\b$attrName\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""")
        val m = regex.find(attrs) ?: return null
        return m.groupValues[1].ifEmpty { m.groupValues[2].ifEmpty { m.groupValues[3] } }
    }

    /**
     * 将简单 HTML `<table>` 内部内容转换为标准 GFM 管道表格。
     *
     * @param tableInner `<table>` 内部 HTML
     * @return GFM Markdown 表格字符串
     */
    private fun convertHtmlTable(tableInner: String): String {
        val rows = TR_TAG_REGEX.findAll(tableInner).map { tr ->
            CELL_TAG_REGEX.findAll(tr.groupValues[1]).map { cell ->
                stripHtmlTags(cell.groupValues[1]).replace("|", "\\|").replace("\n", " ").trim()
            }.toList()
        }.filter { it.isNotEmpty() }.toList()
        if (rows.isEmpty()) return ""
        val colCount = rows.maxOf { it.size }
        val normalizedRows = rows.map { row ->
            if (row.size >= colCount) row else row + List(colCount - row.size) { "" }
        }
        val sb = StringBuilder("\n\n")
        sb.append("| ").append(normalizedRows.first().joinToString(" | ")).append(" |\n")
        sb.append("| ").append(List(colCount) { "---" }.joinToString(" | ")).append(" |\n")
        for (row in normalizedRows.drop(1)) {
            sb.append("| ").append(row.joinToString(" | ")).append(" |\n")
        }
        sb.append("\n")
        return sb.toString()
    }

    /**
     * 剥离残留 HTML 标签并还原基础实体转义。
     *
     * @param raw HTML 片段
     * @return 纯文本
     */
    private fun stripHtmlTags(raw: String): String {
        return raw
            .replace(Regex("(?is)<[^>]+>"), "")
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
    }
}
