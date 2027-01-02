package com.zhige.app.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 原生 Markdown 扩展解析器、遗留 HTML 兼容预处理器与 TOC 锚点一致性单元测试。
 */
class MarkdownParserTest {

    /**
     * 验证遗留 Typora HTML、旧路径 `/pages/<id>/`、`::: notes` 转换，同时保护围栏代码块内原样不变。
     */
    @Test
    fun `遗留兼容预处理应正确转换HTML并保护围栏代码块`() {
        val raw = """
            ::: notes 历史提示
            查看 [旧文章](/pages/a1b2c3/) 与 <span class="orange">橙色高亮</span> 以及 <mark>重点</mark>
            :::

            <figure>
              <img src="/api/files/1/get/demo.png" alt="示例" />
              <figcaption>架构示意图</figcaption>
            </figure>

            <video controls src="https://cdn.example.com/demo.mp4"></video>

            ```html
            <span class="orange">代码块中不应被改写</span>
            ```
        """.trimIndent()

        val processed = LegacyCompatPreprocessor.preprocess(raw)
        assertTrue(processed.contains("::: note 历史提示"))
        assertTrue(processed.contains("(/notes/a1b2c3)"))
        assertTrue(processed.contains("{{color:#e6a23c|橙色高亮}}"))
        assertTrue(processed.contains("==重点=="))
        assertTrue(processed.contains("![架构示意图](/api/files/1/get/demo.png)"))
        assertTrue(processed.contains("```zhige-video\nhttps://cdn.example.com/demo.mp4\n```"))
        assertTrue(processed.contains("""<span class="orange">代码块中不应被改写</span>"""))
    }

    /**
     * 验证 V2 各类 Callout（预设、颜色位置、选项前置、details 折叠与嵌套）以及容器内标题降级不进 TOC。
     */
    @Test
    fun `解析V2嵌套Callout并排除容器内标题进入大纲`() {
        val md = """
            ## 快速开始

            ::: danger flag 关键警告
            ### 容器内小标题不应进大纲
            正文内容
            :::

            ::: {color=#16a34a,icon=check,title="自定义成功框"}
            ::: right
            右对齐落款
            :::
            :::

            ::: details 点击展开源码
            隐藏详情内容
            :::

            ## 快速开始
        """.trimIndent()

        val doc = MarkdownParser.parse(md)
        // 仅顶层两个 H2 进入 TOC 且自动去重
        assertEquals(2, doc.toc.size)
        assertEquals("快速开始", doc.toc[0].id)
        assertEquals("快速开始-1", doc.toc[1].id)

        val dangerCallout = doc.blocks[1] as MarkdownBlock.Callout
        assertEquals("danger", dangerCallout.preset)
        assertEquals("flag", dangerCallout.iconToken)
        assertEquals("关键警告", dangerCallout.title)
        val innerHeading = dangerCallout.children.first() as MarkdownBlock.Heading
        assertTrue(innerHeading.insideContainer)
        assertNull(innerHeading.anchorId)

        val customCallout = doc.blocks[2] as MarkdownBlock.Callout
        assertEquals("#16a34a", customCallout.colorToken)
        assertEquals("check", customCallout.iconToken)
        assertEquals("自定义成功框", customCallout.title)
        val nestedAlign = customCallout.children.first() as MarkdownBlock.AlignContainer
        assertEquals(TextAlignmentMode.RIGHT, nestedAlign.alignment)

        val detailsCallout = doc.blocks[3] as MarkdownBlock.Callout
        assertTrue(detailsCallout.collapsible)
        assertEquals("点击展开源码", detailsCallout.title)
    }

    /**
     * 验证代码分组、高亮行元数据、Mermaid、公式块、行内公式（过滤金额）与卡片列表解析。
     */
    @Test
    fun `解析代码分组高亮行Mermaid公式与卡片列表`() {
        val md = """
            ::: code-group
            ```kotlin{1,3-4} [Main.kt]
            fun main() {
                println("hello")
                val x = 1
                val y = 2
            }
            ```
            ```bash [run.sh]
            echo "ok"
            ```
            :::

            ```mermaid
            graph TD
              A --> B
            ```

            $$
            \sum_{i=1}^{n} i = \frac{n(n+1)}{2}
            $$

            价格为 $100 元，而质能方程为 ${'$'}E=mc^2${'$'}。

            ::: cardList
            - name: 知阁文档
              desc: 个人极简笔记系统
              link: /notes/welcome
            :::
        """.trimIndent()

        val doc = MarkdownParser.parse(md)
        val group = doc.blocks[0] as MarkdownBlock.CodeGroup
        assertEquals(2, group.tabs.size)
        assertEquals("kotlin", group.tabs[0].language)
        assertEquals("Main.kt", group.tabs[0].label)
        assertEquals(setOf(1, 3, 4), group.tabs[0].highlightLines)

        val mermaid = doc.blocks[1] as MarkdownBlock.Mermaid
        assertTrue(mermaid.source.contains("A --> B"))

        val math = doc.blocks[2] as MarkdownBlock.MathBlock
        assertTrue(math.latex.contains("\\sum_{i=1}^{n}"))

        val para = doc.blocks[3] as MarkdownBlock.Paragraph
        val inlineMaths = para.inlines.filterIsInstance<InlineNode.InlineMath>()
        assertEquals(1, inlineMaths.size)
        assertEquals("E=mc^2", inlineMaths.first().latex)
        assertFalse(para.inlines.any { it is InlineNode.InlineMath && it.latex.contains("100") })

        val cardList = doc.blocks[4] as MarkdownBlock.CardList
        assertEquals(1, cardList.items.size)
        assertEquals("知阁文档", cardList.items[0].name)
        assertEquals("/notes/welcome", cardList.items[0].link)
    }

    /**
     * 校验解析器中全部预编译正则均满足 Android ICU4C 语法规范：
     * 字符类之外不允许出现未转义的 `{` 或 `}`（合法量词 `{n}` / `{n,}` / `{n,m}` 除外），
     * 彻底杜绝桌面 JVM 通过但真机抛出 PatternSyntaxException 导致全文降级为纯文本的隐患。
     */
    @Test
    fun `解析器全部正则应符合Android_ICU严格花括号转义规范`() {
        val quantifierAt = Regex("^\\{\\d+(?:,\\d*)?\\}")
        for (regex in MarkdownParser.allCompiledRegexes) {
            val pattern = regex.pattern
            var inCharClass = false
            var i = 0
            while (i < pattern.length) {
                val c = pattern[i]
                if (c == '\\') {
                    // 跳过转义序列，包括 \p{L} 等 Unicode 属性块
                    if (i + 2 < pattern.length && (pattern[i + 1] == 'p' || pattern[i + 1] == 'P') && pattern[i + 2] == '{') {
                        val close = pattern.indexOf('}', i + 3)
                        assertTrue("Unicode 属性块未闭合：$pattern", close > i + 2)
                        i = close + 1
                        continue
                    }
                    i += 2
                    continue
                }
                if (c == '[' && !inCharClass) {
                    inCharClass = true
                    i++
                    continue
                }
                if (c == ']' && inCharClass) {
                    inCharClass = false
                    i++
                    continue
                }
                if (!inCharClass) {
                    if (c == '{') {
                        val qMatch = quantifierAt.find(pattern.substring(i))
                        assertTrue("正则存在未转义的字面量 '{'（Android ICU 报错）：$pattern", qMatch != null)
                        i += qMatch!!.value.length
                        continue
                    }
                    assertFalse("正则存在未转义的字面量 '}'（Android ICU 报错）：$pattern", c == '}')
                }
                i++
            }
        }
    }

    /**
     * 验证行内代码保护、HTML 注释清理、图片徽章链接、中文后自动链接边界与双反引号代码解析。
     */
    @Test
    fun `应正确处理行内代码保护HTML注释与常见边界语法`() {
        val md = """
            <!-- 这是一段不应展示的注释 -->
            使用 `List<String>` 与 ``a ` b`` 以及 ***粗斜体***，访问 https://example.com/docs，继续阅读。

            [![Badge](https://img.example.com/b.svg)](https://example.com/repo)

            | 列1 | 列2 |
            | - | :-: |
            | 值1 | 值2 |
        """.trimIndent()

        val doc = MarkdownParser.parse(md)
        assertEquals(3, doc.blocks.size)

        val p1 = doc.blocks[0] as MarkdownBlock.Paragraph
        assertTrue(p1.inlines.any { it is InlineNode.Code && it.code == "List<String>" })
        assertTrue(p1.inlines.any { it is InlineNode.Code && it.code == "a ` b" })
        assertTrue(p1.inlines.any { it is InlineNode.Link && it.url == "https://example.com/docs" })
        assertFalse(p1.inlines.any { it is InlineNode.Text && it.text.contains("不应展示的注释") })

        val p2 = doc.blocks[1] as MarkdownBlock.Paragraph
        val badgeLink = p2.inlines.filterIsInstance<InlineNode.Link>().firstOrNull()
        assertEquals("https://example.com/repo", badgeLink?.url)
        assertTrue(badgeLink?.children?.firstOrNull() is InlineNode.InlineImage)

        val table = doc.blocks[2] as MarkdownBlock.Table
        assertEquals(2, table.headers.size)
        assertEquals(TableColumnAlign.CENTER, table.alignments[1])
        assertEquals(1, table.rows.size)
    }
}
