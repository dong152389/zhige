package com.zhige.module.ai.model;

import java.util.List;

/**
 * OpenAI 兼容向量嵌入调用结果模型。
 *
 * @param vectors      按输入顺序返回的向量数组列表
 * @param promptTokens 输入 Token 消耗
 * @param totalTokens  总 Token 消耗
 * @param dimensions   实际向量维度
 */
public record AiEmbeddingResult(
        List<float[]> vectors,
        int promptTokens,
        int totalTokens,
        int dimensions
) {
}
