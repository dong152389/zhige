package com.zhige.module.ai.vo;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 管理后台 AI 模型配置视图对象（严禁暴露明文或加密后的 API Key）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiModelConfigVO {

    private String id;
    private String name;
    private String modelType;
    private String provider;
    private String baseUrl;
    private String modelName;
    private String apiKeyMasked;
    private boolean hasApiKey;
    private boolean enabled;

    /**
     * 是否为同类型默认主模型。
     */
    @JsonProperty("isDefault")
    private boolean isDefault;

    private boolean supportsReasoning;
    private Integer contextWindow;
    private Integer maxTokens;
    private BigDecimal temperature;
    private Integer embeddingDimensions;
    private String remark;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
