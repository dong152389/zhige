package com.zhige.module.ai.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 单篇文档向量索引状态明细视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "单篇文档向量索引状态明细视图对象")
public class AiDocIndexStatusVO {

    /**
     * 文档 ID（字符串形式传递雪花主键）。
     */
    @Schema(description = "文档 ID（字符串形式传递雪花主键）", example = "1890000000000000200")
    private String docId;

    /**
     * 文档 Slug。
     */
    @Schema(description = "文档 Slug", example = "spring-boot-4-migration")
    private String docSlug;

    /**
     * 文档标题。
     */
    @Schema(description = "文档标题", example = "Spring Boot 4 迁移指南")
    private String docTitle;

    /**
     * 向量索引状态：PENDING / INDEXING / INDEXED / FAILED / STALE / UNINDEXED。
     */
    @Schema(description = "向量索引状态：PENDING / INDEXING / INDEXED / FAILED / STALE / UNINDEXED", example = "INDEXED", allowableValues = {"PENDING", "INDEXING", "INDEXED", "FAILED", "STALE", "UNINDEXED"})
    private String status;

    /**
     * 已生成的向量分块数量。
     */
    @Schema(description = "已生成的向量分块数量", example = "12")
    private int chunkCount;

    /**
     * 文档索引估算 Token 总数。
     */
    @Schema(description = "文档索引估算 Token 总数", example = "3840")
    private Integer tokenCount;

    /**
     * 构建索引所用的向量模型名称。
     */
    @Schema(description = "构建索引所用的向量模型名称", example = "text-embedding-3-small")
    private String embeddingModelName;

    /**
     * 向量维度。
     */
    @Schema(description = "向量维度", example = "1536")
    private Integer embeddingDimensions;

    /**
     * 最近一次成功完成索引时间。
     */
    @Schema(description = "最近一次成功完成索引时间", example = "2026-04-01T12:00:00")
    private LocalDateTime lastIndexedAt;

    /**
     * 最近一次索引失败原因（成功时为空）。
     */
    @Schema(description = "最近一次索引失败原因（成功时为空）", example = "上游向量接口返回 429 限流")
    private String errorMessage;
}
