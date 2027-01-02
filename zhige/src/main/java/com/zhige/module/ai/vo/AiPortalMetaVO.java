package com.zhige.module.ai.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 门户端 AI 功能元信息响应视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "门户端 AI 功能元信息响应视图对象")
public class AiPortalMetaVO {

    /**
     * 门户 AI 问答功能是否已开启。
     */
    @Schema(description = "门户 AI 问答功能是否已开启", example = "true")
    private boolean enabled;

    /**
     * pgvector 向量检索是否就绪。
     */
    @Schema(description = "pgvector 向量检索是否就绪", example = "true")
    private boolean pgVectorReady;

    /**
     * Tavily 联网搜索能力是否就绪。
     */
    @Schema(description = "Tavily 联网搜索能力是否就绪", example = "false")
    private boolean webSearchReady;

    /**
     * 是否已配置默认对话模型。
     */
    @Schema(description = "是否已配置默认对话模型", example = "true")
    private boolean hasDefaultChatModel;

    /**
     * 是否已配置默认向量模型。
     */
    @Schema(description = "是否已配置默认向量模型", example = "true")
    private boolean hasDefaultEmbeddingModel;

    /**
     * 默认对话模型配置 ID。
     */
    @Schema(description = "默认对话模型配置 ID", example = "1890000000000000001")
    private String defaultChatModelId;

    /**
     * 门户端可供选择的已启用对话模型列表。
     */
    @Schema(description = "门户端可供选择的已启用对话模型列表")
    private List<AiChatModelOptionVO> chatModels;
}
