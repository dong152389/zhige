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
 * Extracts deterministic H2-H4 table of contents, first H1 title, and word counts from Markdown.
 */
public final class MarkdownTocExtractor {

    private static final Pattern FENCE_OPEN_PATTERN = Pattern.compile("^ {0,3}(`{3,}|~{3,})(.*)$");
    private static final Pattern H1_PATTERN = Pattern.compile("^ {0,3}#[ \\t]+(.+?)(?:[ \\t]+#+[ \\t]*)?$");
    private static final Pattern TOC_HEADING_PATTERN = Pattern.compile("^ {0,3}(#{2,4})[ \\t]+(.+?)(?:[ \\t]+#+[ \\t]*)?$");
    private static final Pattern HTML_HEADING_PATTERN = Pattern.compile("^ {0,3}<h([2-4])\\b[^>]*>(.*?)</h\\1>\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern HTML_H1_PATTERN = Pattern.compile("^ {0,3}<h1\\b[^>]*>(.*?)</h1>\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern HTML_TAG_PATTERN = Pattern.compile("<[^>]+>");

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

    private MarkdownTocExtractor() {
    }

    public static List<TocItemVO> extractToc(String markdown) {
        if (StrUtil.isBlank(markdown)) {
            return List.of();
        }
        List<TocItemVO> items = new ArrayList<>();
        Set<String> usedIds = new HashSet<>();
        FenceState fence = new FenceState();

        for (String line : splitLines(markdown)) {
            if (fence.consume(line)) {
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

    private static String stripHtml(String text) {
        return text == null ? "" : HTML_TAG_PATTERN.matcher(text).replaceAll(" ");
    }

    static String slugify(String title) {
        String lower = title.toLowerCase(Locale.ROOT).trim();
        String stripped = NON_SLUG_CHARS_PATTERN.matcher(lower).replaceAll("");
        String hyphenated = WHITESPACE_OR_HYPHEN_PATTERN.matcher(stripped).replaceAll("-");
        String trimmed = stripEdgeHyphens(hyphenated);
        return trimmed.isEmpty() ? "heading" : trimmed;
    }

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

    private static String[] splitLines(String markdown) {
        return markdown.split("\\r\\n|\\n|\\r", -1);
    }

    private static final class FenceState {
        private boolean inside;
        private char markerChar;
        private int markerLength;

        boolean consume(String line) {
            if (isFenceDelimiter(line)) {
                return true;
            }
            return inside;
        }

        boolean isInside() {
            return inside;
        }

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
