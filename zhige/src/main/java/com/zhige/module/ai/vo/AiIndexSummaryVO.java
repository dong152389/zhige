package com.zhige.module.ai.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 知识库向量索引全局统计汇总视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "知识库向量索引全局统计汇总视图对象")
public class AiIndexSummaryVO {

    /**
     * pgvector 向量存储是否已就绪。
     */
    @Schema(description = "pgvector 向量存储是否已就绪", example = "true")
    private boolean pgVectorReady;

    /**
     * pgvector 状态提示信息。
     */
    @Schema(description = "pgvector 状态提示信息", example = "pgvector 扩展已就绪")
    private String pgVectorMessage;

    /**
     * 已完成索引的文档数。
     */
    @Schema(description = "已完成索引的文档数", example = "48")
    private long indexedDocs;

    /**
     * 全站已发布文档总数。
     */
    @Schema(description = "全站已发布文档总数", example = "50")
    private long totalPublishedDocs;

    /**
     * 待索引或索引中的文档数。
     */
    @Schema(description = "待索引或索引中的文档数", example = "1")
    private long pendingDocs;

    /**
     * 索引失败的文档数。
     */
    @Schema(description = "索引失败的文档数", example = "0")
    private long failedDocs;

    /**
     * 内容或模型已变更待重建的过期文档数。
     */
    @Schema(description = "内容或模型已变更待重建的过期文档数", example = "1")
    private long staleDocs;

    /**
     * 知识库向量分块总数。
     */
    @Schema(description = "知识库向量分块总数", example = "620")
    private long totalChunks;

    /**
     * 当前默认向量模型配置 ID。
     */
    @Schema(description = "当前默认向量模型配置 ID", example = "1890000000000000002")
    private String embeddingModelId;

    /**
     * 当前默认向量模型名称。
     */
    @Schema(description = "当前默认向量模型名称", example = "text-embedding-3-small")
    private String embeddingModelName;

    /**
     * 当前默认向量模型配置的向量维度。
     */
    @Schema(description = "当前默认向量模型配置的向量维度", example = "1536")
    private Integer embeddingDimensions;

    /**
     * 已建索引向量维度与当前默认模型维度是否不一致。
     */
    @Schema(description = "已建索引向量维度与当前默认模型维度是否不一致", example = "false")
    private boolean dimensionMismatch;

    /**
     * 现有索引中记录的实际向量维度。
     */
    @Schema(description = "现有索引中记录的实际向量维度", example = "1536")
    private Integer indexedDimensions;

    /**
     * 最近一次完成文档索引的时间。
     */
    @Schema(description = "最近一次完成文档索引的时间", example = "2026-04-01T12:00:00")
    private LocalDateTime lastIndexedAt;

    /**
     * 当前是否正在执行全库重建索引任务。
     */
    @Schema(description = "当前是否正在执行全库重建索引任务", example = "false")
    private boolean rebuilding;
}
