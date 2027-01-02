package com.zhige.module.ai.vo;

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
public class AiModelCatalogItemVO {

    /**
     * 命中的元数据模型 ID。
     */
    private String id;

    /**
     * 命中的标准模型全名（如 {@code openai/gpt-4o-mini}）。
     */
    private String canonicalId;

    /**
     * 模型官方展示名称。
     */
    private String name;

    /**
     * 元数据来源供应商标识。
     */
    private String provider;

    /**
     * 上下文窗口长度（Token 数）。
     */
    private Integer contextWindow;

    /**
     * 最大输出 Token 数。
     */
    private Integer maxTokens;

    /**
     * 是否支持推理思考过程。
     */
    private Boolean supportsReasoning;

    /**
     * 是否支持函数/工具调用。
     */
    private Boolean toolCall;
}
