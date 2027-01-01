package com.zhige.module.ai.enums;

import cn.hutool.core.util.StrUtil;

/**
 * AI 模型用途类型枚举。
 */
public enum AiModelType {

    /**
     * 对话生成模型。
     */
    CHAT,

    /**
     * 文本向量嵌入模型。
     */
    EMBEDDING,

    /**
     * 检索结果语义重排模型。
     */
    RERANK;

    /**
     * 忽略大小写解析模型用途枚举，非法值返回 {@code null}。
     *
     * @param raw 原始类型字符串
     * @return 匹配的枚举值，或 {@code null}
     */
    public static AiModelType parse(String raw) {
        if (StrUtil.isBlank(raw)) {
            return null;
        }
        try {
            return AiModelType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
