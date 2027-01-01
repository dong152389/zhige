package com.zhige.module.ai.vo;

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
public class AiPortalMetaVO {

    private boolean enabled;
    private boolean pgVectorReady;
    private boolean webSearchReady;
    private boolean hasDefaultChatModel;
    private boolean hasDefaultEmbeddingModel;
    private String defaultChatModelId;
    private List<AiChatModelOptionVO> chatModels;
}
