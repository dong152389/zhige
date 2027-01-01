package com.zhige.module.ai.vo;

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
public class AiDocIndexStatusVO {

    private String docId;
    private String docSlug;
    private String docTitle;
    private String status;
    private int chunkCount;
    private Integer tokenCount;
    private String embeddingModelName;
    private Integer embeddingDimensions;
    private LocalDateTime lastIndexedAt;
    private String errorMessage;
}
