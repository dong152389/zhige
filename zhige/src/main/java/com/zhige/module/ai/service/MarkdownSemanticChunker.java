package com.zhige.module.ai.service;

import cn.hutool.core.util.StrUtil;
import com.zhige.module.ai.constant.AiConstants;
import com.zhige.module.ai.model.AiDocChunk;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Markdown 标题层级语义切片器。
 * <p>
 * 按 H1–H4 标题边界切分已发布正文，与 {@code MarkdownTocExtractor} 保持一致的锚点生成规则；
 * 当单章节超过最大长度时按段落/句子拆分为带滑动重叠的子分块，并尽可能保护围栏代码块不被截断。
 */
@Component
public class MarkdownSemanticChunker {

    private static final Pattern FENCE_OPEN_PATTERN = Pattern.compile("^ {0,3}(`{3,}|~{3,})(.*)$");
    private static final Pattern HEADING_PATTERN = Pattern.compile("^ {0,3}(#{1,4})[ \\t]+(.+?)(?:[ \\t]+#+[ \\t]*)?$");
    private static final Pattern CONTAINER_OPEN_PATTERN = Pattern.compile("^ {0,3}:::[ \\t]*\\S.*$");
    private static final Pattern CONTAINER_CLOSE_PATTERN = Pattern.compile("^ {0,3}:::[ \\t]*$");
    private static final Pattern INLINE_IMAGE_PATTERN = Pattern.compile("!\\[([^\\]]*)]\\([^)]*\\)");
    private static final Pattern INLINE_LINK_PATTERN = Pattern.compile("\\[([^\\]]+)]\\([^)]*\\)");
    private static final Pattern INLINE_CODE_PATTERN = Pattern.compile("`([^`]+)`");
    private static final Pattern BOLD_STAR_PATTERN = Pattern.compile("\\*\\*([^*]+)\\*\\*");
    private static final Pattern BOLD_UNDER_PATTERN = Pattern.compile("(?<!\\w)__([^_]+)__(?!\\w)");
    private static final Pattern ITALIC_STAR_PATTERN = Pattern.compile("\\*([^*]+)\\*");
    private static final Pattern ITALIC_UNDER_PATTERN = Pattern.compile("(?<!\\w)_([^_]+)_(?!\\w)");
    private static final Pattern STRIKE_PATTERN = Pattern.compile("~~([^~]+)~~");
    private static final Pattern NON_SLUG_CHARS_PATTERN = Pattern.compile("[^\\p{L}\\p{N}\\s_-]");
    private static final Pattern WHITESPACE_OR_HYPHEN_PATTERN = Pattern.compile("[\\s-]+");
    private static final Pattern SENTENCE_SPLIT_PATTERN = Pattern.compile("(?<=[。！？；!?;\n])");

    /**
     * 使用默认最大分块长度（800 字符）与滑动重叠（120 字符）切分 Markdown 文档。
     *
     * @param docTitle 文档标题（用作无 H1 章节时的兜底根面包屑）
     * @param markdown 已发布的 Markdown 正文
     * @return 按顺序编号的语义分块列表
     */
    public List<AiDocChunk> chunk(String docTitle, String markdown) {
        return chunk(docTitle, markdown, AiConstants.DEFAULT_CHUNK_MAX_CHARS, AiConstants.DEFAULT_CHUNK_OVERLAP_CHARS);
    }

    /**
     * 按 H1–H4 标题语义边界切分 Markdown 文档，并支持自定义最大分块长度与滑动重叠长度。
     *
     * @param docTitle     文档标题
     * @param markdown     已发布的 Markdown 正文
     * @param maxChars     单分块目标最大字符数
     * @param overlapChars 长章节拆分时相邻分块间的滑动重叠字符数
     * @return 按顺序编号的语义分块列表
     */
    public List<AiDocChunk> chunk(String docTitle, String markdown, int maxChars, int overlapChars) {
        if (StrUtil.isBlank(markdown)) {
            return List.of();
        }
        int safeMaxChars = Math.max(200, maxChars);
        int safeOverlap = Math.min(Math.max(0, overlapChars), safeMaxChars / 3);
        String fallbackTitle = StrUtil.trimToEmpty(docTitle);

        List<Section> sections = parseSections(markdown, fallbackTitle);
        List<AiDocChunk> chunks = new ArrayList<>();
        int chunkIndex = 0;

        for (Section section : sections) {
            String body = section.body.toString().trim();
            if (body.isEmpty()) {
                continue;
            }
            List<String> pieces = splitSectionBody(body, safeMaxChars, safeOverlap);
            for (String piece : pieces) {
                String trimmedPiece = piece.trim();
                if (trimmedPiece.isEmpty()) {
                    continue;
                }
                chunks.add(new AiDocChunk(
                        chunkIndex++,
                        section.headingId,
                        section.headingPath,
                        trimmedPiece,
                        trimmedPiece.length()
                ));
            }
        }
        return chunks;
    }

    /**
     * 逐行解析 Markdown，跳过围栏代码块与容器块内部标题，构建章节序列与 TOC 一致的锚点。
     *
     * @param markdown      原始 Markdown 文本
     * @param fallbackTitle 文档标题兜底值
     * @return 章节列表
     */
    private List<Section> parseSections(String markdown, String fallbackTitle) {
        List<Section> sections = new ArrayList<>();
        Set<String> usedTocIds = new HashSet<>();
        String[] headingStack = new String[4];
        String currentHeadingId = "";
        String currentHeadingPath = fallbackTitle;
        Section currentSection = new Section(currentHeadingId, currentHeadingPath);
        sections.add(currentSection);

        FenceState fence = new FenceState();
        int containerDepth = 0;
        String[] lines = markdown.split("\\r\\n|\\n|\\r", -1);

        for (String line : lines) {
            if (fence.consume(line)) {
                currentSection.body.append(line).append('\n');
                continue;
            }
            if (CONTAINER_OPEN_PATTERN.matcher(line).matches()) {
                containerDepth++;
                currentSection.body.append(line).append('\n');
                continue;
            }
            if (CONTAINER_CLOSE_PATTERN.matcher(line).matches()) {
                if (containerDepth > 0) {
                    containerDepth--;
                }
                currentSection.body.append(line).append('\n');
                continue;
            }
            if (containerDepth > 0) {
                currentSection.body.append(line).append('\n');
                continue;
            }
            Matcher headingMatcher = HEADING_PATTERN.matcher(line);
            if (!headingMatcher.matches()) {
                currentSection.body.append(line).append('\n');
                continue;
            }

            int level = headingMatcher.group(1).length();
            String headingTitle = cleanInlineMarkdown(headingMatcher.group(2)).trim();
            if (headingTitle.isEmpty()) {
                currentSection.body.append(line).append('\n');
                continue;
            }

            headingStack[level - 1] = headingTitle;
            for (int i = level; i < headingStack.length; i++) {
                headingStack[i] = null;
            }
            // 与阅读端大纲保持一致：仅 H2–H4 生成唯一章节锚点 ID
            if (level >= 2 && level <= 4) {
                currentHeadingId = uniqueSlug(slugify(headingTitle), usedTocIds);
            } else {
                currentHeadingId = "";
            }
            currentHeadingPath = buildBreadcrumb(headingStack, fallbackTitle);

            currentSection = new Section(currentHeadingId, currentHeadingPath);
            currentSection.body.append(line).append('\n');
            sections.add(currentSection);
        }
        return sections;
    }

    /**
     * 将单个章节文本拆分为若干长度受控且尽量保护代码块的片段。
     *
     * @param body         章节正文
     * @param maxChars     最大分块字符数
     * @param overlapChars 重叠字符数
     * @return 拆分后的文本片段列表
     */
    private List<String> splitSectionBody(String body, int maxChars, int overlapChars) {
        if (body.length() <= maxChars) {
            return List.of(body);
        }
        List<AtomicBlock> blocks = splitAtomicBlocks(body);
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean currentEndsWithCode = false;

        for (AtomicBlock block : blocks) {
            String blockText = block.text.trim();
            if (blockText.isEmpty()) {
                continue;
            }

            if (block.codeFence) {
                // 代码块尽量保持完整：若当前缓冲区加上代码块超出上限，则先输出缓冲区
                if (current.length() > 0 && current.length() + 2 + blockText.length() > maxChars) {
                    result.add(current.toString().trim());
                    current.setLength(0);
                    currentEndsWithCode = false;
                }
                if (blockText.length() <= maxChars) {
                    appendBlock(current, blockText);
                    currentEndsWithCode = true;
                } else {
                    // 极长代码块单独成块（避免把语法围栏切碎导致不可读）
                    if (blockText.length() <= maxChars * 2) {
                        result.add(blockText);
                    } else {
                        result.addAll(splitOversizedCodeBlock(blockText, maxChars));
                    }
                    current.setLength(0);
                    currentEndsWithCode = false;
                }
                continue;
            }

            if (blockText.length() > maxChars) {
                String proseToSplit = blockText;
                if (current.length() > 0 && current.length() <= Math.max(80, overlapChars)) {
                    // 避免仅含章节标题的极短片段被单独切出为一个无正文分块
                    proseToSplit = current.toString().trim() + "\n\n" + blockText;
                    current.setLength(0);
                    currentEndsWithCode = false;
                } else if (current.length() > 0) {
                    result.add(current.toString().trim());
                    current.setLength(0);
                    currentEndsWithCode = false;
                }
                result.addAll(splitLongProse(proseToSplit, maxChars, overlapChars));
                continue;
            }

            if (current.length() > 0 && current.length() + 2 + blockText.length() > maxChars) {
                String emitted = current.toString().trim();
                result.add(emitted);
                current.setLength(0);
                // 仅当上一块不是围栏代码块时才携带尾部重叠，避免破坏代码上下文
                if (!currentEndsWithCode && overlapChars > 0) {
                    String overlap = takeTailOverlap(emitted, overlapChars);
                    if (StrUtil.isNotBlank(overlap)) {
                        current.append(overlap);
                    }
                }
                currentEndsWithCode = false;
            }
            appendBlock(current, blockText);
            currentEndsWithCode = false;
        }

        if (current.length() > 0) {
            result.add(current.toString().trim());
        }
        return result;
    }

    /**
     * 将章节拆分为原子块：完整的围栏代码块作为不可拆块，其余文本按空行拆分为自然段。
     *
     * @param body 章节正文
     * @return 原子块列表
     */
    private List<AtomicBlock> splitAtomicBlocks(String body) {
        List<AtomicBlock> blocks = new ArrayList<>();
        StringBuilder buffer = new StringBuilder();
        FenceState fence = new FenceState();
        String[] lines = body.split("\\r\\n|\\n|\\r", -1);

        for (String line : lines) {
            boolean wasInside = fence.isInside();
            boolean isDelimiter = fence.isFenceDelimiter(line);
            boolean nowInside = fence.isInside();

            if (!wasInside && isDelimiter && nowInside) {
                // 代码块开始：先冲刷普通段落
                flushBlock(blocks, buffer, false);
                buffer.append(line).append('\n');
                continue;
            }
            if (wasInside && isDelimiter && !nowInside) {
                // 代码块结束：整体封存为代码块
                buffer.append(line).append('\n');
                flushBlock(blocks, buffer, true);
                continue;
            }
            if (nowInside) {
                buffer.append(line).append('\n');
                continue;
            }
            if (line.trim().isEmpty()) {
                flushBlock(blocks, buffer, false);
            } else {
                buffer.append(line).append('\n');
            }
        }
        flushBlock(blocks, buffer, fence.isInside());
        return blocks;
    }

    /**
     * 按句子边界拆分超长自然段并保留滑动重叠。
     *
     * @param text         超长段落文本
     * @param maxChars     最大字符数
     * @param overlapChars 重叠字符数
     * @return 拆分后的文本片段列表
     */
    private List<String> splitLongProse(String text, int maxChars, int overlapChars) {
        String[] sentences = SENTENCE_SPLIT_PATTERN.split(text);
        List<String> pieces = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        for (String sentence : sentences) {
            if (sentence == null || sentence.isEmpty()) {
                continue;
            }
            if (sentence.length() > maxChars) {
                if (current.length() > 0) {
                    pieces.add(current.toString().trim());
                    current.setLength(0);
                }
                int step = Math.max(1, maxChars - overlapChars);
                for (int start = 0; start < sentence.length(); start += step) {
                    int end = Math.min(sentence.length(), start + maxChars);
                    pieces.add(sentence.substring(start, end).trim());
                    if (end >= sentence.length()) {
                        break;
                    }
                }
                continue;
            }

            if (current.length() > 0 && current.length() + sentence.length() > maxChars) {
                String emitted = current.toString().trim();
                pieces.add(emitted);
                current.setLength(0);
                String overlap = takeTailOverlap(emitted, overlapChars);
                if (StrUtil.isNotBlank(overlap)) {
                    current.append(overlap);
                }
            }
            current.append(sentence);
        }
        if (current.length() > 0) {
            pieces.add(current.toString().trim());
        }
        return pieces;
    }

    /**
     * 对超长围栏代码块按行拆分，并为每个子块补齐围栏开闭标记。
     *
     * @param codeBlock 完整围栏代码块
     * @param maxChars  目标最大字符数
     * @return 保持语法合法的代码子块列表
     */
    private List<String> splitOversizedCodeBlock(String codeBlock, int maxChars) {
        String[] lines = codeBlock.split("\\n", -1);
        if (lines.length <= 2) {
            return List.of(codeBlock);
        }
        String openFence = lines[0];
        String closeFence = lines[lines.length - 1].trim().startsWith("`") || lines[lines.length - 1].trim().startsWith("~")
                ? lines[lines.length - 1]
                : "```";
        int endExclusive = lines[lines.length - 1].equals(closeFence) ? lines.length - 1 : lines.length;

        List<String> pieces = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        current.append(openFence).append('\n');
        for (int i = 1; i < endExclusive; i++) {
            String line = lines[i];
            if (current.length() > openFence.length() + 1 && current.length() + line.length() + closeFence.length() + 2 > maxChars) {
                current.append(closeFence);
                pieces.add(current.toString());
                current.setLength(0);
                current.append(openFence).append('\n');
            }
            current.append(line).append('\n');
        }
        current.append(closeFence);
        pieces.add(current.toString());
        return pieces;
    }

    /**
     * 截取文本末尾指定字符数作为下一分块的滑动重叠上下文。
     *
     * @param text         已输出的分块文本
     * @param overlapChars 重叠字符数
     * @return 尾部重叠文本
     */
    private String takeTailOverlap(String text, int overlapChars) {
        if (StrUtil.isBlank(text) || overlapChars <= 0) {
            return "";
        }
        if (text.length() <= overlapChars) {
            return text;
        }
        return text.substring(text.length() - overlapChars).trim();
    }

    /**
     * 将原子块内容追加到当前缓冲区。
     *
     * @param current   当前缓冲区
     * @param blockText 待追加文本
     */
    private void appendBlock(StringBuilder current, String blockText) {
        if (current.length() > 0) {
            current.append("\n\n");
        }
        current.append(blockText);
    }

    /**
     * 冲刷临时缓冲区到原子块列表。
     *
     * @param blocks    原子块输出列表
     * @param buffer    临时缓冲区
     * @param codeFence 是否为围栏代码块
     */
    private void flushBlock(List<AtomicBlock> blocks, StringBuilder buffer, boolean codeFence) {
        if (buffer.length() == 0) {
            return;
        }
        String text = buffer.toString();
        buffer.setLength(0);
        if (!text.trim().isEmpty()) {
            blocks.add(new AtomicBlock(text, codeFence));
        }
    }

    /**
     * 将当前标题层级栈组装为“一级 > 二级 > 三级”面包屑路径。
     *
     * @param headingStack  H1–H4 标题栈
     * @param fallbackTitle 兜底文档标题
     * @return 面包屑路径字符串
     */
    private String buildBreadcrumb(String[] headingStack, String fallbackTitle) {
        List<String> parts = new ArrayList<>(5);
        for (String title : headingStack) {
            if (StrUtil.isNotBlank(title)) {
                parts.add(title);
            }
        }
        if (parts.isEmpty()) {
            return fallbackTitle;
        }
        // 当正文未写 H1 时，将文档标题作为根面包屑前置，避免丢失文章上下文
        if (StrUtil.isBlank(headingStack[0]) && StrUtil.isNotBlank(fallbackTitle)
                && !fallbackTitle.equalsIgnoreCase(parts.getFirst())) {
            parts.addFirst(fallbackTitle);
        }
        return String.join(" > ", parts);
    }

    /**
     * 清洗常见行内 Markdown 语法，保持与 {@code MarkdownTocExtractor} 一致的标题归一化结果。
     *
     * @param text 原始标题文本
     * @return 纯文本标题
     */
    private String cleanInlineMarkdown(String text) {
        String result = INLINE_IMAGE_PATTERN.matcher(text).replaceAll("$1");
        result = INLINE_LINK_PATTERN.matcher(result).replaceAll("$1");
        result = INLINE_CODE_PATTERN.matcher(result).replaceAll("$1");
        result = BOLD_STAR_PATTERN.matcher(result).replaceAll("$1");
        result = BOLD_UNDER_PATTERN.matcher(result).replaceAll("$1");
        result = STRIKE_PATTERN.matcher(result).replaceAll("$1");
        result = ITALIC_STAR_PATTERN.matcher(result).replaceAll("$1");
        result = ITALIC_UNDER_PATTERN.matcher(result).replaceAll("$1");
        return result;
    }

    /**
     * 将标题文本归一化为与阅读端 TOC 完全一致的 URL 锚点 slug。
     *
     * @param title 清洗后的标题文本
     * @return 锚点 slug
     */
    static String slugify(String title) {
        String lower = title.toLowerCase(Locale.ROOT).trim();
        String stripped = NON_SLUG_CHARS_PATTERN.matcher(lower).replaceAll("");
        String hyphenated = WHITESPACE_OR_HYPHEN_PATTERN.matcher(stripped).replaceAll("-");
        int start = 0;
        int end = hyphenated.length();
        while (start < end && hyphenated.charAt(start) == '-') {
            start++;
        }
        while (end > start && hyphenated.charAt(end - 1) == '-') {
            end--;
        }
        String trimmed = hyphenated.substring(start, end);
        return trimmed.isEmpty() ? "heading" : trimmed;
    }

    /**
     * 为章节锚点去重，冲突时追加数字后缀。
     *
     * @param base    基础锚点名
     * @param usedIds 已使用锚点集合
     * @return 唯一锚点 ID
     */
    private String uniqueSlug(String base, Set<String> usedIds) {
        if (usedIds.add(base)) {
            return base;
        }
        int suffix = 1;
        while (true) {
            String candidate = base + "-" + suffix;
            if (usedIds.add(candidate)) {
                return candidate;
            }
            suffix++;
        }
    }

    /**
     * 内部章节承载对象。
     */
    private static final class Section {
        private final String headingId;
        private final String headingPath;
        private final StringBuilder body = new StringBuilder();

        /**
         * 构造章节对象。
         *
         * @param headingId   章节锚点 ID
         * @param headingPath 面包屑路径
         */
        private Section(String headingId, String headingPath) {
            this.headingId = headingId;
            this.headingPath = headingPath;
        }
    }

    /**
     * 原子文本块记录。
     *
     * @param text      文本内容
     * @param codeFence 是否为围栏代码块
     */
    private record AtomicBlock(String text, boolean codeFence) {
    }

    /**
     * 围栏代码块状态跟踪器。
     */
    private static final class FenceState {
        private boolean inside;
        private char markerChar;
        private int markerLength;

        /**
         * 消费单行文本并判断该行是否属于代码块围栏边界或内部。
         *
         * @param line 当前文本行
         * @return 属于代码块时返回 {@code true}
         */
        boolean consume(String line) {
            if (isFenceDelimiter(line)) {
                return true;
            }
            return inside;
        }

        /**
         * 判断当前是否位于代码块内部。
         *
         * @return 位于代码块内部返回 {@code true}
         */
        boolean isInside() {
            return inside;
        }

        /**
         * 判断当前行是否为围栏开闭分隔行并在匹配时切换状态。
         *
         * @param line 当前文本行
         * @return 是分隔行返回 {@code true}
         */
        boolean isFenceDelimiter(String line) {
            if (!inside) {
                Matcher open = FENCE_OPEN_PATTERN.matcher(line);
                if (open.matches()) {
                    String fence = open.group(1);
                    String info = open.group(2);
                    char ch = fence.charAt(0);
                    if (ch == '`' && info.indexOf('`') >= 0) {
                        return false;
                    }
                    inside = true;
                    markerChar = ch;
                    markerLength = fence.length();
                    return true;
                }
                return false;
            }
            int i = 0;
            int spaces = 0;
            while (i < line.length() && line.charAt(i) == ' ' && spaces < 3) {
                i++;
                spaces++;
            }
            int run = 0;
            while (i < line.length() && line.charAt(i) == markerChar) {
                i++;
                run++;
            }
            if (run >= markerLength) {
                while (i < line.length() && (line.charAt(i) == ' ' || line.charAt(i) == '\t')) {
                    i++;
                }
                if (i == line.length()) {
                    inside = false;
                    markerChar = 0;
                    markerLength = 0;
                    return true;
                }
            }
            return false;
        }
    }
}
