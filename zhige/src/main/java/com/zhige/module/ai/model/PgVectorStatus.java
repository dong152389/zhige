package com.zhige.module.ai.model;

/**
 * PostgreSQL pgvector 向量库健康就绪状态。
 *
 * @param ready   是否已连接并完成表结构初始化
 * @param message 状态说明或不可用原因
 */
public record PgVectorStatus(
        boolean ready,
        String message
) {
}
