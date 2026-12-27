package com.zhige.module.doc.service;

import cn.hutool.core.util.StrUtil;
import com.zhige.module.doc.vo.TocItemVO;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Markdown 结构解析工具类，用于确定性提取 H2-H4 目录大纲（TOC）、首个 H1 标题及正文字数统计。
 */
public final class MarkdownTocExtractor {

    private static final Pattern FENCE_OPEN_PATTERN = Pattern.compile("^ {0,3}(`{3,}|~{3,})(.*)$");
    private static final Pattern H1_PATTERN = Pattern.compile("^ {0,3}#[ \\t]+(.+?)(?:[ \\t]+#+[ \\t]*)?$");
    private static final Pattern TOC_HEADING_PATTERN = Pattern.compile("^ {0,3}(#{2,4})[ \\t]+(.+?)(?:[ \\t]+#+[ \\t]*)?$");
    private static final Pattern HTML_HEADING_PATTERN = Pattern.compile("^ {0,3}<h([2-4])\\b[^>]*>(.*?)</h\\1>\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern HTML_H1_PATTERN = Pattern.compile("^ {0,3}<h1\\b[^>]*>(.*?)</h1>\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern HTML_TAG_PATTERN = Pattern.compile("<[^>]+>");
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

    private static final Pattern CONTAINER_MARKER_PATTERN = Pattern.compile("^ {0,3}::+.*$");
    private static final Pattern HR_PATTERN = Pattern.compile("^ {0,3}(?:\\*{3,}|-{3,}|_{3,})[ \\t]*$");
    private static final Pattern HEADING_PREFIX_PATTERN = Pattern.compile("^ {0,3}#{1,6}[ \\t]+");
    private static final Pattern BLOCKQUOTE_PREFIX_PATTERN = Pattern.compile("^ {0,3}(?:>[ \\t]?)+");
    private static final Pattern LIST_PREFIX_PATTERN = Pattern.compile("^ {0,6}(?:[-*+]|\\d+\\.)[ \\t]+(?:\\[[ xX]][ \\t]+)?");
    private static final Pattern HTML_COMMENT_PATTERN = Pattern.compile("<!--.*?-->", Pattern.DOTALL);
    private static final Pattern NON_SLUG_CHARS_PATTERN = Pattern.compile("[^\\p{L}\\p{N}\\s_-]");
    private static final Pattern WHITESPACE_OR_HYPHEN_PATTERN = Pattern.compile("[\\s-]+");
    private static final Pattern WORD_TOKEN_PATTERN = Pattern.compile(
            "[\\u4E00-\\u9FFF\\u3400-\\u4DBF\\uF900-\\uFAFF]|[A-Za-z0-9]+(?:['’-][A-Za-z0-9]+)*"
    );

    /**
     * 私有构造函数，防止工具类被实例化。
     */
    private MarkdownTocExtractor() {
    }

    /**
     * 从 Markdown 文本中提取 H2-H4 级大纲列表，忽略代码块围栏与容器块内部标题。
     *
     * @param markdown Markdown 原始文本
     * @return 按出现顺序排列且锚点唯一的目录大纲项列表
     */
    public static List<TocItemVO> extractToc(String markdown) {
        if (StrUtil.isBlank(markdown)) {
            return List.of();
        }
        List<TocItemVO> items = new ArrayList<>();
        Set<String> usedIds = new HashSet<>();
        FenceState fence = new FenceState();
        int containerDepth = 0;

        for (String line : splitLines(markdown)) {
            if (fence.consume(line)) {
                continue;
            }
            if (CONTAINER_OPEN_PATTERN.matcher(line).matches()) {
                containerDepth++;
                continue;
            }
            if (CONTAINER_CLOSE_PATTERN.matcher(line).matches()) {
                if (containerDepth > 0) {
                    containerDepth--;
                }
                continue;
            }
            // vdoing 容器内（如 ::: warning 中用作强调句的 <h2>）不作为大纲标题
            if (containerDepth > 0) {
                continue;
            }
            Matcher matcher = TOC_HEADING_PATTERN.matcher(line);
            int level;
            String rawTitle;
            if (matcher.matches()) {
                level = matcher.group(1).length();
                rawTitle = matcher.group(2);
            } else {
                // 兼容 vdoing / Typora 导出的原始 HTML 标题
                Matcher htmlMatcher = HTML_HEADING_PATTERN.matcher(line);
                if (!htmlMatcher.matches()) {
                    continue;
                }
                level = Integer.parseInt(htmlMatcher.group(1));
                rawTitle = stripHtml(htmlMatcher.group(2));
            }
            String title = cleanInlineMarkdown(rawTitle).trim();
            if (title.isEmpty()) {
                continue;
            }
            String id = uniqueSlug(slugify(title), usedIds);
            items.add(TocItemVO.builder()
                    .id(id)
                    .title(title)
                    .level(level)
                    .build());
        }
        return items;
    }

    /**
     * 提取 Markdown 文本中首个不在代码块围栏内的 H1 标题（兼容原始 HTML {@code <h1>} 标签）。
     *
     * @param markdown Markdown 原始文本
     * @return 清洗行内语法后的首个 H1 标题；不存在时返回 {@code null}
     */
    public static String extractFirstH1(String markdown) {
        if (StrUtil.isBlank(markdown)) {
            return null;
        }
        FenceState fence = new FenceState();
        for (String line : splitLines(markdown)) {
            if (fence.consume(line)) {
                continue;
            }
            Matcher matcher = H1_PATTERN.matcher(line);
            if (matcher.matches()) {
                String title = cleanInlineMarkdown(matcher.group(1)).trim();
                if (!title.isEmpty()) {
                    return title;
                }
            }
            Matcher htmlMatcher = HTML_H1_PATTERN.matcher(line);
            if (htmlMatcher.matches()) {
                String title = cleanInlineMarkdown(stripHtml(htmlMatcher.group(1))).trim();
                if (!title.isEmpty()) {
                    return title;
                }
            }
        }
        return null;
    }

    /**
     * 统计 Markdown 文本的字数（按单个汉字与英文/数字词元计数）。
     *
     * @param markdown Markdown 原始文本
     * @return 统计得到的总字数
     */
    public static int countWords(String markdown) {
        if (StrUtil.isBlank(markdown)) {
            return 0;
        }
        String withoutComments = HTML_COMMENT_PATTERN.matcher(markdown).replaceAll(" ");
        StringBuilder cleaned = new StringBuilder(withoutComments.length());
        FenceState fence = new FenceState();

        for (String line : splitLines(withoutComments)) {
            if (fence.isFenceDelimiter(line)) {
                continue;
            }
            if (fence.isInside()) {
                cleaned.append(line).append(' ');
                continue;
            }
            if (CONTAINER_MARKER_PATTERN.matcher(line).matches() || HR_PATTERN.matcher(line).matches()) {
                continue;
            }
            String stripped = stripHtml(line);
            stripped = HEADING_PREFIX_PATTERN.matcher(stripped).replaceFirst("");
            stripped = BLOCKQUOTE_PREFIX_PATTERN.matcher(stripped).replaceFirst("");
            stripped = LIST_PREFIX_PATTERN.matcher(stripped).replaceFirst("");
            stripped = cleanInlineMarkdown(stripped);
            stripped = stripped.replace('|', ' ').replace('`', ' ');
            cleaned.append(stripped).append(' ');
        }

        Matcher matcher = WORD_TOKEN_PATTERN.matcher(cleaned);
        int count = 0;
        while (matcher.find()) {
            count++;
        }
        return count;
    }

    /**
     * 剥离文本中的 HTML 标签并替换为空格。
     *
     * @param text 待处理的原始文本
     * @return 移除 HTML 标签后的文本；输入为 {@code null} 时返回空字符串
     */
    private static String stripHtml(String text) {
        return text == null ? "" : HTML_TAG_PATTERN.matcher(text).replaceAll(" ");
    }

    /**
     * 将标题文本归一化为适合 URL 锚点使用的 slug 字符串。
     *
     * @param title 原始标题文本
     * @return 归一化后的锚点标识；若结果为空则回退为 {@code "heading"}
     */
    static String slugify(String title) {
        String lower = title.toLowerCase(Locale.ROOT).trim();
        String stripped = NON_SLUG_CHARS_PATTERN.matcher(lower).replaceAll("");
        String hyphenated = WHITESPACE_OR_HYPHEN_PATTERN.matcher(stripped).replaceAll("-");
        String trimmed = stripEdgeHyphens(hyphenated);
        return trimmed.isEmpty() ? "heading" : trimmed;
    }

    /**
     * 为基础锚点生成在当前集合中唯一的标识，发生冲突时依次追加数字后缀。
     *
     * @param base    基础锚点标识
     * @param usedIds 已占用的锚点标识集合（本方法会将最终结果写入该集合）
     * @return 保证唯一的锚点标识
     */
    private static String uniqueSlug(String base, Set<String> usedIds) {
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
     * 去除字符串首尾连续的短横线字符。
     *
     * @param value 待裁剪字符串
     * @return 去除首尾 {@code -} 后的字符串
     */
    private static String stripEdgeHyphens(String value) {
        int start = 0;
        int end = value.length();
        while (start < end && value.charAt(start) == '-') {
            start++;
        }
        while (end > start && value.charAt(end - 1) == '-') {
            end--;
        }
        return value.substring(start, end);
    }

    /**
     * 清洗常见行内 Markdown 语法标记（图片、链接、行内代码、加粗、删除线、斜体），仅保留可读纯文本。
     *
     * @param text 待清洗的行内文本
     * @return 清洗后的纯文本
     */
    private static String cleanInlineMarkdown(String text) {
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
     * 按 CRLF、LF 或 CR 换行符拆分文本行，并保留末尾空行。
     *
     * @param markdown Markdown 原始文本
     * @return 拆分后的文本行数组
     */
    private static String[] splitLines(String markdown) {
        return markdown.split("\\r\\n|\\n|\\r", -1);
    }

    /**
     * 围栏代码块状态跟踪器，用于在逐行扫描时识别围栏开闭边界并跳过代码内容。
     */
    private static final class FenceState {
        private boolean inside;
        private char markerChar;
        private int markerLength;

        /**
         * 消费当前文本行并判断该行是否属于代码块围栏（含边界行与内部行）。
         *
         * @param line 当前扫描的文本行
         * @return 若当前行为围栏边界行或位于围栏内部则返回 {@code true}，否则返回 {@code false}
         */
        boolean consume(String line) {
            if (isFenceDelimiter(line)) {
                return true;
            }
            return inside;
        }

        /**
         * 判断当前扫描位置是否处于代码块围栏内部。
         *
         * @return 若位于围栏内部则返回 {@code true}，否则返回 {@code false}
         */
        boolean isInside() {
            return inside;
        }

        /**
         * 检测当前行是否为代码块围栏的开启或闭合分隔行，并在匹配时切换状态。
         *
         * @param line 当前扫描的文本行
         * @return 若该行为围栏开启或闭合行则返回 {@code true}，否则返回 {@code false}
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
