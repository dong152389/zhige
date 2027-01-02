package com.zhige.app.markdown

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight

/**
 * 纯 Kotlin 轻量词法语法高亮器（对齐 Web 端 Shiki `github-light` / `github-dark` 配色）。
 *
 * 零 JNI 与大体积外部依赖，覆盖技术笔记高频语言（Kotlin/Java/TypeScript/JavaScript/Python/
 * Go/Rust/SQL/Shell/YAML/JSON/XML/HTML/CSS/Dockerfile/Nginx/C/C++），离线秒级渲染。
 */
object SyntaxHighlighter {

    private data class Palette(
        val plain: Color,
        val keyword: Color,
        val string: Color,
        val comment: Color,
        val number: Color,
        val type: Color,
        val annotation: Color,
        val property: Color,
    )

    private val lightPalette = Palette(
        plain = Color(0xFF1E293B),
        keyword = Color(0xFFCF222E),
        string = Color(0xFF0A3069),
        comment = Color(0xFF6E7781),
        number = Color(0xFF0550AE),
        type = Color(0xFF953800),
        annotation = Color(0xFF8250DF),
        property = Color(0xFF116329),
    )

    private val darkPalette = Palette(
        plain = Color(0xFFDBE4F0),
        keyword = Color(0xFFFF7B72),
        string = Color(0xFFA5D6FF),
        comment = Color(0xFF8B949E),
        number = Color(0xFF79C0FF),
        type = Color(0xFFFFA657),
        annotation = Color(0xFFD2A8FF),
        property = Color(0xFF7EE787),
    )

    private val COMMON_KEYWORDS = setOf(
        "fun", "val", "var", "class", "interface", "object", "enum", "sealed", "data", "override",
        "private", "public", "protected", "internal", "open", "abstract", "final", "static", "void",
        "return", "if", "else", "when", "switch", "case", "default", "for", "while", "do", "break",
        "continue", "try", "catch", "finally", "throw", "throws", "new", "import", "package", "export",
        "from", "as", "is", "in", "by", "suspend", "coroutine", "async", "await", "function", "const",
        "let", "type", "extends", "implements", "super", "this", "true", "false", "null", "nil", "None",
        "def", "lambda", "with", "yield", "pass", "raise", "except", "elif", "and", "or", "not",
        "func", "struct", "defer", "go", "chan", "select", "range", "map", "fn", "mut", "pub", "impl",
        "trait", "match", "use", "mod", "crate", "where", "ref", "move", "unsafe",
    )

    private val SQL_KEYWORDS = setOf(
        "select", "from", "where", "join", "left", "right", "inner", "outer", "on", "group", "by",
        "order", "having", "limit", "offset", "insert", "into", "values", "update", "set", "delete",
        "create", "alter", "drop", "table", "index", "view", "primary", "key", "foreign", "unique",
        "not", "null", "and", "or", "as", "distinct", "count", "sum", "avg", "max", "min", "union",
        "all", "case", "when", "then", "else", "end", "exists", "between", "like", "in", "desc", "asc",
    )

    private val SHELL_KEYWORDS = setOf(
        "if", "then", "else", "elif", "fi", "for", "in", "do", "done", "while", "case", "esac",
        "function", "export", "local", "readonly", "return", "exit", "echo", "set", "cd", "sudo",
        "docker", "kubectl", "git", "mvn", "npm", "pnpm", "gradle", "curl",
    )

    private val DOCKER_KEYWORDS = setOf(
        "FROM", "RUN", "CMD", "LABEL", "EXPOSE", "ENV", "ADD", "COPY", "ENTRYPOINT", "VOLUME",
        "USER", "WORKDIR", "ARG", "HEALTHCHECK", "SHELL", "AS",
    )

    /**
     * 对单行代码执行语法着色，返回可直接渲染的 Compose [AnnotatedString]。
     *
     * @param line     单行代码纯文本
     * @param language 语言标识（小写）
     * @param isDark   当前是否为暗黑主题
     * @return 着色后的 [AnnotatedString]
     */
    fun highlightLine(line: String, language: String, isDark: Boolean): AnnotatedString {
        val p = if (isDark) darkPalette else lightPalette
        val lang = language.lowercase()

        return buildAnnotatedString {
            append(line)
            addStyle(SpanStyle(color = p.plain), 0, line.length)
            if (line.isEmpty()) return@buildAnnotatedString

            // 整行或尾注释处理
            val trimmed = line.trimStart()
            if ((lang in setOf("python", "py", "bash", "sh", "shell", "zsh", "yaml", "yml", "dockerfile", "nginx", "toml", "properties") && trimmed.startsWith("#")) ||
                (lang == "sql" && trimmed.startsWith("--")) ||
                trimmed.startsWith("//") || trimmed.startsWith("/*") || trimmed.startsWith("*")
            ) {
                addStyle(SpanStyle(color = p.comment, fontStyle = FontStyle.Italic), 0, line.length)
                return@buildAnnotatedString
            }

            // YAML 键名高亮
            if (lang == "yaml" || lang == "yml") {
                val keyMatch = Regex("^(\\s*-?\\s*)([A-Za-z0-9_.-]+)(\\s*:)").find(line)
                if (keyMatch != null) {
                    val start = keyMatch.groups[2]!!.range.first
                    val end = keyMatch.groups[2]!!.range.last + 1
                    addStyle(SpanStyle(color = p.property, fontWeight = FontWeight.Medium), start, end)
                }
            }

            // JSON 键名高亮
            if (lang == "json" || lang == "jsonc") {
                Regex("\"([^\"\\\\]|\\\\.)*\"(?=\\s*:)").findAll(line).forEach { m ->
                    addStyle(SpanStyle(color = p.property), m.range.first, m.range.last + 1)
                }
            }

            // 字符串字面量
            val stringRegex = Regex("\"(?:[^\"\\\\]|\\\\.)*\"|'(?:[^'\\\\]|\\\\.)*'|`(?:[^`\\\\]|\\\\.)*`")
            val stringRanges = mutableListOf<IntRange>()
            stringRegex.findAll(line).forEach { m ->
                // JSON 键已着色为 property，不覆盖
                val isJsonKey = (lang == "json" || lang == "jsonc") &&
                    line.substring((m.range.last + 1).coerceAtMost(line.length)).trimStart().startsWith(":")
                if (!isJsonKey) {
                    addStyle(SpanStyle(color = p.string), m.range.first, m.range.last + 1)
                }
                stringRanges += m.range
            }

            // 行尾 `//` 注释
            val lineCommentIdx = findOutsideRanges(line, "//", stringRanges)
            val effectiveEnd = if (lineCommentIdx >= 0) {
                addStyle(SpanStyle(color = p.comment, fontStyle = FontStyle.Italic), lineCommentIdx, line.length)
                lineCommentIdx
            } else {
                line.length
            }

            val codeSlice = line.substring(0, effectiveEnd)

            // 注解 / 装饰器 `@Annotation`
            Regex("@[A-Za-z_][A-Za-z0-9_]*").findAll(codeSlice).forEach { m ->
                if (!overlaps(m.range, stringRanges)) {
                    addStyle(SpanStyle(color = p.annotation), m.range.first, m.range.last + 1)
                }
            }

            // 数字字面量
            Regex("\\b(?:0x[0-9a-fA-F_]+|\\d+(?:\\.\\d+)?[fFdDlL]?)\\b").findAll(codeSlice).forEach { m ->
                if (!overlaps(m.range, stringRanges)) {
                    addStyle(SpanStyle(color = p.number), m.range.first, m.range.last + 1)
                }
            }

            // 关键字与大驼峰类型名
            Regex("\\b[A-Za-z_][A-Za-z0-9_]*\\b").findAll(codeSlice).forEach { m ->
                if (overlaps(m.range, stringRanges)) return@forEach
                val word = m.value
                val isKw = when (lang) {
                    "sql" -> word.lowercase() in SQL_KEYWORDS
                    "bash", "sh", "shell", "zsh" -> word in SHELL_KEYWORDS
                    "dockerfile" -> word.uppercase() in DOCKER_KEYWORDS
                    else -> word in COMMON_KEYWORDS
                }
                when {
                    isKw -> addStyle(
                        SpanStyle(color = p.keyword, fontWeight = FontWeight.Medium),
                        m.range.first,
                        m.range.last + 1,
                    )
                    word.length >= 2 && word[0].isUpperCase() && word.any { it.isLowerCase() } -> {
                        addStyle(SpanStyle(color = p.type), m.range.first, m.range.last + 1)
                    }
                }
            }
        }
    }

    /**
     * 在给定字符串区域外查找子串首次出现的位置。
     */
    private fun findOutsideRanges(text: String, needle: String, excluded: List<IntRange>): Int {
        var idx = text.indexOf(needle)
        while (idx >= 0) {
            if (excluded.none { idx in it }) return idx
            idx = text.indexOf(needle, idx + needle.length)
        }
        return -1
    }

    /**
     * 判断目标区间是否与任一受保护区间重叠。
     */
    private fun overlaps(target: IntRange, ranges: List<IntRange>): Boolean =
        ranges.any { target.first <= it.last && it.first <= target.last }
}
