package com.zhige.app.markdown

/**
 * 解析后的完整 Markdown 文档抽象语法树与大纲索引。
 *
 * @property blocks 顶层块级节点列表
 * @property toc    提取出的文档大纲条目（仅包含顶层未嵌套在容器内的 `H2`–`H4`）
 */
data class MarkdownDocument(
    val blocks: List<MarkdownBlock>,
    val toc: List<TocEntry>,
)

/**
 * 文档大纲索引条目，与后端 `published_toc_json` 及 AI 引用 `headingId` 100% 对齐。
 *
 * @property id         唯一标题锚点 ID
 * @property title      纯文本标题
 * @property level      标题层级（2..4）
 * @property blockIndex 对应顶层 [MarkdownDocument.blocks] 中的索引，供列表平滑滚动定位
 */
data class TocEntry(
    val id: String,
    val title: String,
    val level: Int,
    val blockIndex: Int,
)

/**
 * 文本或容器水平对齐方式。
 */
enum class TextAlignmentMode {
    LEFT,
    CENTER,
    RIGHT,
    JUSTIFY,
}

/**
 * 表格列对齐方式。
 */
enum class TableColumnAlign {
    LEFT,
    CENTER,
    RIGHT,
}

/**
 * Markdown 块级 AST 节点密封基类。
 */
sealed interface MarkdownBlock {

    /**
     * 标题块（H1–H6）。
     *
     * @property level           标题级别（1..6）
     * @property inlines         行内富文本节点
     * @property plainText       清理行内标记后的纯文本标题
     * @property anchorId        文档内唯一锚点 ID（容器内降级标题为 `null`）
     * @property insideContainer 是否位于 `:::` 容器内部（容器内标题不计入 TOC）
     */
    data class Heading(
        val level: Int,
        val inlines: List<InlineNode>,
        val plainText: String,
        val anchorId: String?,
        val insideContainer: Boolean = false,
    ) : MarkdownBlock

    /**
     * 普通段落块。
     */
    data class Paragraph(
        val inlines: List<InlineNode>,
    ) : MarkdownBlock

    /**
     * 增强围栏代码块（支持文件名标签、行号、高亮行集合与语法高亮）。
     *
     * @property language       语言标识（如 `kotlin`、`java`、`ts`）
     * @property label          可选文件名或标签头（来自 `[Label]`）
     * @property code           代码纯文本
     * @property highlightLines 需要高亮显示的 1-indexed 行号集合（来自 `{1,3-5}`）
     */
    data class CodeBlock(
        val language: String,
        val label: String?,
        val code: String,
        val highlightLines: Set<Int> = emptySet(),
    ) : MarkdownBlock

    /**
     * 多标签代码分组块（`::: code-group`）。
     *
     * @property tabs 代码标签页列表
     */
    data class CodeGroup(
        val tabs: List<CodeBlock>,
    ) : MarkdownBlock

    /**
     * Mermaid 图表块（交由本地离线 assets 渲染并支持全屏缩放）。
     */
    data class Mermaid(
        val source: String,
    ) : MarkdownBlock

    /**
     * 独立数学公式块（`$$...$$`，交由本地离线 KaTeX 渲染）。
     */
    data class MathBlock(
        val latex: String,
    ) : MarkdownBlock

    /**
     * 知阁 V2 扩展提示框容器（支持经典预设、11 种命名色/Hex 颜色、20 种内置图标/Emoji、可折叠 `details` 与嵌套）。
     *
     * @property preset      预设类型（如 `tip`、`info`、`note`、`warning`、`danger`、`details`、`theorem`、`custom`）
     * @property colorToken  颜色标识（命名色或 `#Hex`）
     * @property iconToken   图标名称或 Emoji（可为空）
     * @property title       展示标题
     * @property hideTitle   是否隐藏标题栏（`notitle`）
     * @property collapsible 是否默认折叠展开（`::: details`）
     * @property children    嵌套子块列表
     */
    data class Callout(
        val preset: String,
        val colorToken: String,
        val iconToken: String?,
        val title: String,
        val hideTitle: Boolean = false,
        val collapsible: Boolean = false,
        val children: List<MarkdownBlock> = emptyList(),
    ) : MarkdownBlock

    /**
     * 对齐布局容器（`::: center` / `right` / `left` / `justify`）。
     */
    data class AlignContainer(
        val alignment: TextAlignmentMode,
        val children: List<MarkdownBlock>,
    ) : MarkdownBlock

    /**
     * 经典引用块（`>`）。
     */
    data class BlockQuote(
        val children: List<MarkdownBlock>,
    ) : MarkdownBlock

    /**
     * 有序/无序/任务列表块。
     *
     * @property ordered     是否为有序列表
     * @property startNumber 有序列表起始编号
     * @property items       列表项集合
     */
    data class ListBlock(
        val ordered: Boolean,
        val startNumber: Int = 1,
        val items: List<ListItem>,
    ) : MarkdownBlock

    /**
     * 列表单项。
     *
     * @property inlines     主行富文本
     * @property checked     GFM 任务列表勾选状态（非任务项为 `null`）
     * @property children    嵌套子块（如子列表或续行段落）
     */
    data class ListItem(
        val inlines: List<InlineNode>,
        val checked: Boolean? = null,
        val children: List<MarkdownBlock> = emptyList(),
    )

    /**
     * GFM 表格块。
     */
    data class Table(
        val headers: List<List<InlineNode>>,
        val alignments: List<TableColumnAlign>,
        val rows: List<List<List<InlineNode>>>,
    ) : MarkdownBlock

    /**
     * 水平分割线（`---` / `***`）。
     */
    data object ThematicBreak : MarkdownBlock

    /**
     * 独立大图块（支持点击全屏双指缩放预览）。
     */
    data class ImageBlock(
        val url: String,
        val alt: String,
    ) : MarkdownBlock

    /**
     * 历史遗留 `<video>` 转换后的原生播放/跳转卡片。
     */
    data class VideoCard(
        val url: String,
    ) : MarkdownBlock

    /**
     * 普通卡片列表（`::: cardList`）。
     */
    data class CardList(
        val items: List<CardListItem>,
    ) : MarkdownBlock

    /**
     * 图文卡片列表（`::: cardImgList`）。
     */
    data class CardImgList(
        val items: List<CardImgListItem>,
    ) : MarkdownBlock
}

/**
 * `::: cardList` 单条卡片数据模型。
 */
data class CardListItem(
    val name: String = "",
    val desc: String = "",
    val avatar: String = "",
    val link: String = "",
    val bgColor: String = "",
    val textColor: String = "",
)

/**
 * `::: cardImgList` 单条图文卡片数据模型。
 */
data class CardImgListItem(
    val img: String = "",
    val link: String = "",
    val name: String = "",
    val desc: String = "",
    val author: String = "",
    val avatar: String = "",
)

/**
 * 行内富文本 AST 节点密封基类。
 */
sealed interface InlineNode {
    /** 纯文本片段。 */
    data class Text(val text: String) : InlineNode

    /** 粗体节点。 */
    data class Bold(val children: List<InlineNode>) : InlineNode

    /** 斜体节点。 */
    data class Italic(val children: List<InlineNode>) : InlineNode

    /** 删除线节点。 */
    data class Strikethrough(val children: List<InlineNode>) : InlineNode

    /** 行内代码片段。 */
    data class Code(val code: String) : InlineNode

    /** 行内数学公式（`$...$`）。 */
    data class InlineMath(val latex: String) : InlineNode

    /** 荧光高亮文本（`==...==` / `<mark>`）。 */
    data class Highlight(val children: List<InlineNode>) : InlineNode

    /** 自定义前景色文本（`{{color:...|...}}`）。 */
    data class Colored(val colorValue: String, val children: List<InlineNode>) : InlineNode

    /** 超链接节点（支持站内笔记跳转与外链打开）。 */
    data class Link(val url: String, val children: List<InlineNode>) : InlineNode

    /** 行内小图节点。 */
    data class InlineImage(val url: String, val alt: String) : InlineNode

    /** 硬换行符。 */
    data object LineBreak : InlineNode
}
