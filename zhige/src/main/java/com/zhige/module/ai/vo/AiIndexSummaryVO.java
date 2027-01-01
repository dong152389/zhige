package com.zhige.module.ai.vo;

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
public class AiIndexSummaryVO {

    private boolean pgVectorReady;
    private String pgVectorMessage;
    private long indexedDocs;
    private long totalPublishedDocs;
    private long pendingDocs;
    private long failedDocs;
    private long staleDocs;
    private long totalChunks;
    private String embeddingModelId;
    private String embeddingModelName;
    private Integer embeddingDimensions;
    private boolean dimensionMismatch;
    private Integer indexedDimensions;
    private LocalDateTime lastIndexedAt;
    private boolean rebuilding;
}
