package com.zhige.module.ai.model;

import java.util.List;

/**
 * 语义重排调用结果模型。
 *
 * @param items        按相关性降序排列的重排结果项列表
 * @param promptTokens 输入 Token 消耗
 * @param totalTokens  总 Token 消耗
 * @param degraded     是否因异常或接口不兼容发生了优雅降级
 */
public record AiRerankResult(
        List<AiRerankItem> items,
        int promptTokens,
        int totalTokens,
        boolean degraded
) {
}
