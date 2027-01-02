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
}
