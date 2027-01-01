package com.zhige.module.ai.model;

/**
 * 单条语义重排结果项。
 *
 * @param index 对应原始候选文档列表的下标
 * @param score 重排相关性得分
 */
public record AiRerankItem(
        int index,
        double score
) {
}
