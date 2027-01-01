package com.zhige.module.ai.event;

/**
 * Embedding 向量模型可用或变更领域事件。
 * <p>
 * 当管理员新增、更新、启用或切换默认 Embedding 模型后在事务提交后发布，
 * 用于驱动后台异步扫描并补齐尚未写入 PostgreSQL 向量库的已发布文档。
 *
 * @param modelConfigId 变更的 Embedding 模型配置 ID
 * @param reason        触发原因说明（用于中文日志记录）
 */
public record AiEmbeddingModelReadyEvent(Long modelConfigId, String reason) {
}
