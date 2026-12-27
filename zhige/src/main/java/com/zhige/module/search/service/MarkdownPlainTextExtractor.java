package com.zhige.module.search.service;

import cn.hutool.core.util.StrUtil;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Markdown 纯文本提取工具，用于将 Markdown 转换为纯净文本并生成不含 HTML 标签的居中检索摘要片段。
 */
public final class MarkdownPlainTextExtractor {

    /** 默认检索摘要最大长度。 */
    public static final int DEFAULT_SNIPPET_LENGTH = 140;

    private static final Pattern HTML_COMMENT_PATTERN = Pattern.compile("<!--.*?-->", Pattern.DOTALL);
    private static final Pattern HTML_TAG_PATTERN = Pattern.compile("<[^>]+>");
    private static final Pattern FENCE_LINE_PATTERN = Pattern.compile("(?m)^ {0,3}(?:`{3,}|~{3,})[^\\n]*$");
    private static final Pattern CONTAINER_MARKER_PATTERN = Pattern.compile("(?m)^ {0,3}:+:[^\\n]*$");
    private static final Pattern HEADING_PREFIX_PATTERN = Pattern.compile("(?m)^ {0,3}#{1,6}[ \\t]+");
    private static final Pattern HEADING_CLOSING_PATTERN = Pattern.compile("(?m)[ \\t]+#+[ \\t]*$");
    private static final Pattern BLOCKQUOTE_PREFIX_PATTERN = Pattern.compile("(?m)^ {0,3}(?:>[ \\t]?)+");
    private static final Pattern LIST_PREFIX_PATTERN = Pattern.compile("(?m)^ {0,6}(?:[-*+]|\\d+\\.)[ \\t]+(?:\\[[ xX]][ \\t]+)?");
    private static final Pattern HR_PATTERN = Pattern.compile("(?m)^ {0,3}(?:\\*{3,}|-{3,}|_{3,})[ \\t]*$");
    private static final Pattern TABLE_SEPARATOR_PATTERN = Pattern.compile("(?m)^[ \\t]*\\|?(?:[ \\t]*:?-{2,}:?[ \\t]*\\|)+[ \\t]*:?-{2,}:?[ \\t]*\\|?[ \\t]*$");
    private static final Pattern INLINE_IMAGE_PATTERN = Pattern.compile("!\\[[^\\]]*]\\([^)]*\\)");
    private static final Pattern INLINE_LINK_PATTERN = Pattern.compile("\\[([^\\]]+)]\\([^)]*\\)");
    private static final Pattern INLINE_CODE_PATTERN = Pattern.compile("`([^`]+)`");
    private static final Pattern BOLD_STAR_PATTERN = Pattern.compile("\\*\\*([^*]+)\\*\\*");
    private static final Pattern BOLD_UNDER_PATTERN = Pattern.compile("(?<!\\w)__([^_]+)__(?!\\w)");
    private static final Pattern ITALIC_STAR_PATTERN = Pattern.compile("\\*([^*\\n]+)\\*");
    private static final Pattern ITALIC_UNDER_PATTERN = Pattern.compile("(?<!\\w)_([^_\\n]+)_(?!\\w)");
    private static final Pattern STRIKE_PATTERN = Pattern.compile("~~([^~]+)~~");
    private static final Pattern WHITESPACE_PATTERN = Pattern.compile("\\s+");
    private static final Pattern CARD_LIST_BLOCK_PATTERN = Pattern.compile("(?ms)^ {0,3}:::[ \\t]*(?:cardList|cardImgList)[ \\t]*\\n(.*?)^ {0,3}:::[ \\t]*$");
    private static final Pattern CARD_LIST_COMMENT_PATTERN = Pattern.compile("\\s+#.*$");

    /**
     * 私有构造器，禁止实例化工具类。
     */
    private MarkdownPlainTextExtractor() {
    }

    /**
     * 将 Markdown 源码清洗为不含语法标记和 HTML 标签的规范化纯文本。
     *
     * @param markdown 原始 Markdown 文本
     * @return 清洗并折叠空白字符后的纯文本
     */
    public static String toPlainText(String markdown) {
        if (StrUtil.isBlank(markdown)) {
            return "";
        }
        String text = markdown.replace("\r\n", "\n").replace('\r', '\n');
        text = HTML_COMMENT_PATTERN.matcher(text).replaceAll(" ");
        // 兼容历史笔记 / Typora 导出的原始 HTML：去除标签仅保留文本
        text = HTML_TAG_PATTERN.matcher(text).replaceAll(" ");
        text = replaceCardListBlocks(text);
        text = FENCE_LINE_PATTERN.matcher(text).replaceAll(" ");
        text = CONTAINER_MARKER_PATTERN.matcher(text).replaceAll(" ");
        text = HR_PATTERN.matcher(text).replaceAll(" ");
        text = TABLE_SEPARATOR_PATTERN.matcher(text).replaceAll(" ");
        text = HEADING_PREFIX_PATTERN.matcher(text).replaceAll("");
        text = HEADING_CLOSING_PATTERN.matcher(text).replaceAll("");
        text = BLOCKQUOTE_PREFIX_PATTERN.matcher(text).replaceAll("");
        text = LIST_PREFIX_PATTERN.matcher(text).replaceAll("");
        text = INLINE_IMAGE_PATTERN.matcher(text).replaceAll(" ");
        text = INLINE_LINK_PATTERN.matcher(text).replaceAll("$1");
        text = INLINE_CODE_PATTERN.matcher(text).replaceAll("$1");
        text = BOLD_STAR_PATTERN.matcher(text).replaceAll("$1");
        text = BOLD_UNDER_PATTERN.matcher(text).replaceAll("$1");
        text = STRIKE_PATTERN.matcher(text).replaceAll("$1");
        text = ITALIC_STAR_PATTERN.matcher(text).replaceAll("$1");
        text = ITALIC_UNDER_PATTERN.matcher(text).replaceAll("$1");
        text = text.replace('|', ' ');
        return WHITESPACE_PATTERN.matcher(text).replaceAll(" ").trim();
    }

    /**
     * 将 cardList 容器块替换为卡片名称与简介拼接的纯文本，避免 YAML 字段进入摘要与检索内容。
     *
     * @param text 已规范换行的 Markdown 文本
     * @return 替换后的文本
     */
    private static String replaceCardListBlocks(String text) {
        Matcher matcher = CARD_LIST_BLOCK_PATTERN.matcher(text);
        StringBuffer buffer = new StringBuffer();
        while (matcher.find()) {
            String rendered = extractCardListText(matcher.group(1));
            matcher.appendReplacement(buffer, Matcher.quoteReplacement(" " + rendered + " "));
        }
        matcher.appendTail(buffer);
        return buffer.toString();
    }

    /**
     * 从 cardList / cardImgList 容器内的 YAML 文本中提取卡片名称、简介与作者。
     *
     * @param body 容器内部原始文本
     * @return 拼接后的卡片文本
     */
    private static String extractCardListText(String body) {
        StringBuilder builder = new StringBuilder();
        for (String rawLine : body.split("\n")) {
            String line = rawLine.trim();
            if (line.isEmpty() || line.startsWith("```") || line.startsWith("~~~")) {
                continue;
            }
            line = CARD_LIST_COMMENT_PATTERN.matcher(line).replaceAll("");
            String entry = line.startsWith("- ") ? line.substring(2).trim() : line;
            int colon = entry.indexOf(':');
            if (colon <= 0) {
                continue;
            }
            String key = entry.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            if (!"name".equals(key) && !"desc".equals(key) && !"author".equals(key)) {
                continue;
            }
            String value = unquoteYamlValue(entry.substring(colon + 1).trim());
            if (!value.isEmpty()) {
                if (!builder.isEmpty()) {
                    builder.append(' ');
                }
                builder.append(value);
            }
        }
        return builder.toString();
    }

    /**
     * 去掉 YAML 标量值的包裹引号并还原常见转义。
     *
     * @param value 原始值文本
     * @return 去引号后的值
     */
    private static String unquoteYamlValue(String value) {
        if (value.length() >= 2) {
            char first = value.charAt(0);
            char last = value.charAt(value.length() - 1);
            if (first == '\'' && last == '\'') {
                return value.substring(1, value.length() - 1).replace("''", "'");
            }
            if (first == '"' && last == '"') {
                return value.substring(1, value.length() - 1).replace("\\\"", "\"").replace("\\\\", "\\");
            }
        }
        return value;
    }

    /**
     * 使用默认最大长度从纯文本中提取围绕关键词居中的搜索摘要片段。
     *
     * @param plainText 已提取的纯文本正文
     * @param query     用户检索关键词
     * @return 裁剪后的纯文本摘要片段
     */
    public static String extractSnippet(String plainText, String query) {
        return extractSnippet(plainText, query, DEFAULT_SNIPPET_LENGTH);
    }

    /**
     * 从 Markdown 正文开头提取纯文本导语摘要，尽量在词边界处截断并控制长度上限。
     *
     * @param markdown     原始 Markdown 正文
     * @param targetLength 目标摘要长度
     * @param maxLength    摘要绝对最大长度
     * @return 提取后的纯文本摘要
     */
    public static String extractExcerpt(String markdown, int targetLength, int maxLength) {
        String plain = toPlainText(markdown);
        if (plain.isEmpty()) {
            return "";
        }
        int safeMax = Math.max(1, maxLength);
        int safeTarget = Math.min(Math.max(1, targetLength), safeMax);
        if (plain.length() <= safeTarget) {
            return plain;
        }
        int cutLimit = Math.max(1, safeTarget - 3);
        int end = trimToBoundaryEnd(plain, cutLimit);
        if (end <= 0) {
            end = cutLimit;
        }
        String candidate = plain.substring(0, end).trim() + "...";
        return candidate.length() > safeMax ? candidate.substring(0, safeMax) : candidate;
    }

    /**
     * 从纯文本中提取围绕首个关键词命中位置的搜索摘要片段，必要时在首尾添加省略号。
     *
     * @param plainText 已提取的纯文本正文
     * @param query     用户检索关键词
     * @param maxLength 摘要片段最大字符数（最小按 20 处理）
     * @return 纯文本检索摘要片段
     */
    public static String extractSnippet(String plainText, String query, int maxLength) {
        if (StrUtil.isBlank(plainText)) {
            return "";
        }
        String normalized = WHITESPACE_PATTERN.matcher(plainText).replaceAll(" ").trim();
        int safeMax = Math.max(20, maxLength);
        if (normalized.length() <= safeMax) {
            return normalized;
        }

        int matchIndex = findFirstMatchIndex(normalized, query);
        if (matchIndex < 0) {
            int end = trimToBoundaryEnd(normalized, safeMax);
            return normalized.substring(0, end).trim() + "...";
        }

        int start = Math.max(0, matchIndex - safeMax / 3);
        int end = Math.min(normalized.length(), start + safeMax);
        if (end == normalized.length()) {
            start = Math.max(0, end - safeMax);
        }

        start = trimToBoundaryStart(normalized, start, matchIndex);
        end = trimToBoundaryEnd(normalized, end);
        if (end <= start) {
            start = Math.max(0, matchIndex - safeMax / 3);
            end = Math.min(normalized.length(), start + safeMax);
        }

        String prefix = start > 0 ? "..." : "";
        String suffix = end < normalized.length() ? "..." : "";
        return prefix + normalized.substring(start, end).trim() + suffix;
    }

    /**
     * 在文本中忽略大小写查找完整查询串或任意空格分词的最早命中下标。
     *
     * @param text  规范化后的纯文本
     * @param query 检索关键词
     * @return 首个命中下标，未命中时返回 {@code -1}
     */
    private static int findFirstMatchIndex(String text, String query) {
        if (StrUtil.isBlank(query)) {
            return -1;
        }
        String lowerText = text.toLowerCase(Locale.ROOT);
        String trimmedQuery = query.trim().toLowerCase(Locale.ROOT);
        int direct = lowerText.indexOf(trimmedQuery);
        if (direct >= 0) {
            return direct;
        }
        int earliest = -1;
        for (String token : trimmedQuery.split("\\s+")) {
            if (token.isEmpty()) {
                continue;
            }
            int idx = lowerText.indexOf(token);
            if (idx >= 0 && (earliest < 0 || idx < earliest)) {
                earliest = idx;
            }
        }
        return earliest;
    }

    /**
     * 将摘要起始下标向后微调至空白词边界，避免截断 ASCII 单词。
     *
     * @param text       规范化后的纯文本
     * @param start      原始起始下标
     * @param matchIndex 关键词命中下标（调整上限）
     * @return 调整后的起始下标
     */
    private static int trimToBoundaryStart(String text, int start, int matchIndex) {
        if (start <= 0 || start >= text.length()) {
            return start;
        }
        if (Character.isWhitespace(text.charAt(start - 1))) {
            return start;
        }
        if (isAsciiWordChar(text.charAt(start)) && isAsciiWordChar(text.charAt(start - 1))) {
            int limit = Math.min(matchIndex, start + 15);
            for (int i = start; i < limit; i++) {
                if (Character.isWhitespace(text.charAt(i))) {
                    return i + 1;
                }
            }
        }
        return start;
    }

    /**
     * 将摘要结束下标向前微调至空白词边界，避免截断 ASCII 单词。
     *
     * @param text 规范化后的纯文本
     * @param end  原始结束下标
     * @return 调整后的结束下标
     */
    private static int trimToBoundaryEnd(String text, int end) {
        if (end >= text.length() || end <= 0) {
            return Math.min(text.length(), Math.max(0, end));
        }
        if (Character.isWhitespace(text.charAt(end)) || Character.isWhitespace(text.charAt(end - 1))) {
            return end;
        }
        if (isAsciiWordChar(text.charAt(end)) && isAsciiWordChar(text.charAt(end - 1))) {
            int limit = Math.max(0, end - 15);
            for (int i = end; i > limit; i--) {
                if (Character.isWhitespace(text.charAt(i))) {
                    return i;
                }
            }
        }
        return end;
    }

    /**
     * 判断字符是否为 ASCII 字母或数字。
     *
     * @param ch 待判断字符
     * @return 若属于 {@code [a-zA-Z0-9]} 则返回 {@code true}
     */
    private static boolean isAsciiWordChar(char ch) {
        return (ch >= 'a' && ch <= 'z')
                || (ch >= 'A' && ch <= 'Z')
                || (ch >= '0' && ch <= '9');
    }
}
