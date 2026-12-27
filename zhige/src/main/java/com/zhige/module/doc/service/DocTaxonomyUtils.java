package com.zhige.module.doc.service;

import cn.hutool.core.util.StrUtil;
import com.zhige.common.api.ErrorCode;
import com.zhige.common.exception.BizException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class DocTaxonomyUtils {

    public static final int MAX_CATEGORY_LENGTH = 64;
    public static final int MAX_TAG_COUNT = 10;
    public static final int MAX_TAG_LENGTH = 24;

    private DocTaxonomyUtils() {
    }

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
