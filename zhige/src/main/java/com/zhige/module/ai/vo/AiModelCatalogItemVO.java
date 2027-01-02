package com.zhige.module.ai.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 模型元数据库单条匹配结果视图对象（来源于缓存的 models.dev 数据）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "模型元数据库单条匹配结果视图对象（来源于缓存的 models.dev 数据）")
public class AiModelCatalogItemVO {

    /**
     * 命中的元数据模型 ID。
     */
    @Schema(description = "命中的元数据模型 ID", example = "gpt-4o-mini")
    private String id;

    /**
     * 命中的标准模型全名（如 {@code openai/gpt-4o-mini}）。
     */
    @Schema(description = "命中的标准模型全名", example = "openai/gpt-4o-mini")
    private String canonicalId;

    /**
     * 模型官方展示名称。
     */
    @Schema(description = "模型官方展示名称", example = "GPT-4o mini")
    private String name;

    /**
     * 元数据来源供应商标识。
     */
    @Schema(description = "元数据来源供应商标识", example = "openai")
    private String provider;

    /**
     * 上下文窗口长度（Token 数）。
     */
    @Schema(description = "上下文窗口长度（Token 数）", example = "128000")
    private Integer contextWindow;

    /**
     * 最大输出 Token 数。
     */
    @Schema(description = "最大输出 Token 数", example = "16384")
    private Integer maxTokens;

    /**
     * 是否支持推理思考过程。
     */
    @Schema(description = "是否支持推理思考过程", example = "false")
    private Boolean supportsReasoning;

    /**
     * 是否支持函数/工具调用。
     */
    @Schema(description = "是否支持函数/工具调用", example = "true")
    private Boolean toolCall;
}
