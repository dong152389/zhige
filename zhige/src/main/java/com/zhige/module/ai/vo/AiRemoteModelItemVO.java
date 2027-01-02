package com.zhige.module.ai.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 上游 AI 渠道单条可用模型元数据视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiRemoteModelItemVO {

    /**
     * 模型标识 ID（如 {@code gpt-4o-mini}、{@code qwen3-embedding-0.6b}）。
     */
    private String id;

    /**
     * 上游返回的模型归属方标识（可为空）。
     */
    private String ownedBy;

    /**
     * 智能推断的模型用途：CHAT / EMBEDDING / RERANK。
     */
    private String suggestedType;

    /**
     * 智能推断是否支持推理思考过程折叠。
     */
    private boolean suggestedReasoning;

    /**
     * 命中 models.dev 元数据库缓存的上下文窗口长度（Token 数，未命中时为空）。
     */
    private Integer contextWindow;

    /**
     * 命中 models.dev 元数据库缓存的最大输出 Token 数（未命中时为空）。
     */
    private Integer maxTokens;

    /**
     * 命中 models.dev 元数据库缓存的官方展示名称（未命中时为空）。
     */
    private String catalogName;

    /**
     * 是否命中了本地 models.dev 元数据库缓存。
     */
    private boolean catalogMatched;
}
