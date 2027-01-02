package com.zhige.module.ai.vo;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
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
@Schema(description = "管理后台 AI 模型配置视图对象（严禁暴露明文或加密后的 API Key）")
public class AiModelConfigVO {

    /**
     * 模型配置 ID（字符串形式传递雪花主键）。
     */
    @Schema(description = "模型配置 ID（字符串形式传递雪花主键）", example = "1890000000000000001")
    private String id;

    /**
     * 模型配置展示名称。
     */
    @Schema(description = "模型配置展示名称", example = "DeepSeek Chat")
    private String name;

    /**
     * 模型用途：CHAT / EMBEDDING / RERANK。
     */
    @Schema(description = "模型用途：CHAT（对话）/ EMBEDDING（向量嵌入）/ RERANK（重排）", example = "CHAT", allowableValues = {"CHAT", "EMBEDDING", "RERANK"})
    private String modelType;

    /**
     * 供应商/协议标识。
     */
    @Schema(description = "供应商/协议标识", example = "deepseek")
    private String provider;

    /**
     * OpenAI 兼容接口根地址。
     */
    @Schema(description = "OpenAI 兼容接口根地址", example = "https://api.deepseek.com/v1")
    private String baseUrl;

    /**
     * 模型标识名称（Model ID）。
     */
    @Schema(description = "模型标识名称（Model ID）", example = "deepseek-chat")
    private String modelName;

    /**
     * 脱敏展示的 API Key。
     */
    @Schema(description = "脱敏展示的 API Key", example = "sk-****abcd")
    private String apiKeyMasked;

    /**
     * 是否已配置 API Key。
     */
    @Schema(description = "是否已配置 API Key", example = "true")
    private boolean hasApiKey;

    /**
     * 是否启用该模型。
     */
    @Schema(description = "是否启用该模型", example = "true")
    private boolean enabled;

    /**
     * 是否为同类型默认主模型。
     */
    @Schema(description = "是否为同类型默认主模型", example = "true")
    @JsonProperty("isDefault")
    private boolean isDefault;

    /**
     * 是否为支持思考过程折叠的推理模型。
     */
    @Schema(description = "是否为支持思考过程折叠的推理模型", example = "false")
    private boolean supportsReasoning;

    /**
     * 上下文窗口长度（Token 数）。
     */
    @Schema(description = "上下文窗口长度（Token 数）", example = "64000")
    private Integer contextWindow;

    /**
     * 单次最大输出 Token 数。
     */
    @Schema(description = "单次最大输出 Token 数", example = "4096")
    private Integer maxTokens;

    /**
     * 默认采样温度。
     */
    @Schema(description = "默认采样温度（0.0–2.0）", example = "0.7")
    private BigDecimal temperature;

    /**
     * Embedding 向量维度（仅 EMBEDDING 类型有效）。
     */
    @Schema(description = "Embedding 向量维度（仅 EMBEDDING 类型有效）", example = "1024")
    private Integer embeddingDimensions;

    /**
     * 模型备注说明。
     */
    @Schema(description = "模型备注说明", example = "默认对话模型")
    private String remark;

    /**
     * 创建时间。
     */
    @Schema(description = "创建时间", example = "2026-04-01T10:00:00")
    private LocalDateTime createdAt;

    /**
     * 最近更新时间。
     */
    @Schema(description = "最近更新时间", example = "2026-04-01T12:00:00")
    private LocalDateTime updatedAt;
}
