package com.zhige.module.doc.service;

import cn.hutool.core.util.StrUtil;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 文档分类与标签规范化、解析、序列化及匹配工具类。
 */
public final class DocTaxonomyUtils {

    /**
     * 文章分类名称允许的最大字符长度。
     */
    public static final int MAX_CATEGORY_LENGTH = 64;

    /**
     * 单篇文档允许关联的最大标签数量。
     */
    public static final int MAX_TAG_COUNT = 10;

    /**
     * 单个标签允许的最大字符长度。
     */
    public static final int MAX_TAG_LENGTH = 24;

    /**
     * 私有构造函数，防止工具类被实例化。
     */
    private DocTaxonomyUtils() {
    }

    /**
     * 规范化文章分类名称并校验长度限制。
     *
     * @param raw 原始分类文本
     * @return 去除首尾空白后的分类名称；若输入为空白则返回空字符串
     * @throws BizException 当分类长度超过 {@link #MAX_CATEGORY_LENGTH} 时抛出参数错误异常
     */
    public static String normalizeCategory(String raw) {
        if (StrUtil.isBlank(raw)) {
            return "";
        }
        String normalized = raw.trim();
        if (normalized.length() > MAX_CATEGORY_LENGTH) {
            throw new BizException(ErrorCode.BAD_REQUEST, "文章分类不能超过 " + MAX_CATEGORY_LENGTH + " 个字符");
        }
        return normalized;
    }

    /**
     * 将数据库中逗号分隔的标签字符串解析为不可变标签列表。
     *
     * @param stored 数据库存储的标签字符串
     * @return 去除空白项后的标签列表；无有效标签时返回空列表
     */
    public static List<String> parseTags(String stored) {
        if (StrUtil.isBlank(stored)) {
            return List.of();
        }
        String[] parts = stored.split(",");
        List<String> result = new ArrayList<>(parts.length);
        for (String part : parts) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                result.add(trimmed);
            }
        }
        return result.isEmpty() ? List.of() : List.copyOf(result);
    }

    /**
     * 清洗、按大小写不敏感去重并校验标签列表，序列化为逗号分隔字符串。
     *
     * @param tags 原始标签列表
     * @return 序列化后的逗号分隔标签字符串；输入为空时返回空字符串
     * @throws BizException 当单个标签超过长度限制或去重后标签数量超过 {@link #MAX_TAG_COUNT} 时抛出参数错误异常
     */
    public static String serializeTags(List<String> tags) {
        if (tags == null || tags.isEmpty()) {
            return "";
        }
        Map<String, String> deduped = new LinkedHashMap<>();
        for (String raw : tags) {
            if (raw == null) {
                continue;
            }
            String cleaned = raw.trim()
                    .replace(",", "")
                    .replace("，", "")
                    .trim();
            if (cleaned.isEmpty()) {
                continue;
            }
            if (cleaned.length() > MAX_TAG_LENGTH) {
                throw new BizException(ErrorCode.BAD_REQUEST, "单个标签不能超过 " + MAX_TAG_LENGTH + " 个字符");
            }
            String key = cleaned.toLowerCase(Locale.ROOT);
            if (!deduped.containsKey(key)) {
                if (deduped.size() >= MAX_TAG_COUNT) {
                    throw new BizException(ErrorCode.BAD_REQUEST, "文章标签最多支持 " + MAX_TAG_COUNT + " 个");
                }
                deduped.put(key, cleaned);
            }
        }
        return String.join(",", deduped.values());
    }

    /**
     * 判断存储的标签字符串中是否包含指定标签（忽略大小写）。
     *
     * @param storedTags 数据库存储的逗号分隔标签字符串
     * @param targetTag  待匹配的目标标签
     * @return 若存在匹配标签则返回 {@code true}，否则返回 {@code false}
     */
    public static boolean hasTag(String storedTags, String targetTag) {
        if (StrUtil.isBlank(storedTags) || StrUtil.isBlank(targetTag)) {
            return false;
        }
        String target = targetTag.trim();
        for (String tag : parseTags(storedTags)) {
            if (tag.equalsIgnoreCase(target)) {
                return true;
            }
        }
        return false;
    }
}
