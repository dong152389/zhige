package com.zhige.module.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * AI 知识库文档向量索引状态实体，对应数据库 {@code ai_doc_index_status} 表。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("ai_doc_index_status")
public class AiDocIndexStatus {

    /**
     * 关联的文档节点主键 ID（手动输入，与 {@code doc_node.id} 一致）。
     */
    @TableId(value = "doc_id", type = IdType.INPUT)
    private Long docId;

    /**
     * 内容来源类型，默认 NOTE。
     */
    @TableField("source_type")
    private String sourceType;

    /**
     * 文档标题快照。
     */
    @TableField("doc_title")
    private String docTitle;

    /**
     * 文档 Slug 快照。
     */
    @TableField("doc_slug")
    private String docSlug;

    /**
     * 文档可见性快照（PUBLIC / PRIVATE）。
     */
    private String visibility;

    /**
     * 已发布正文 SHA-256 哈希。
     */
    @TableField("content_hash")
    private String contentHash;

    /**
     * 生成向量所使用的 Embedding 模型配置 ID。
     */
    @TableField("embedding_model_id")
    private Long embeddingModelId;

    /**
     * Embedding 模型名称快照。
     */
    @TableField("embedding_model_name")
    private String embeddingModelName;

    /**
     * 生成的向量维度。
     */
    @TableField("embedding_dimensions")
    private Integer embeddingDimensions;

    /**
     * 切片分块总数。
     */
    @TableField("chunk_count")
    private Integer chunkCount;

    /**
     * 索引状态：PENDING / INDEXING / INDEXED / FAILED。
     */
    @TableField("index_status")
    private String indexStatus;

    /**
     * 最近一次失败原因说明。
     */
    @TableField("error_message")
    private String errorMessage;

    /**
     * 最后索引完成时间。
     */
    @TableField("last_indexed_at")
    private LocalDateTime lastIndexedAt;

    /**
     * 记录更新时间。
     */
    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
