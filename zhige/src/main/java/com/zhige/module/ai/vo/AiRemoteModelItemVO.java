package com.zhige.module.ai.vo;

import io.swagger.v3.oas.annotations.media.Schema;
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
@Schema(description = "上游 AI 渠道单条可用模型元数据视图对象")
public class AiRemoteModelItemVO {

    /**
     * 模型标识 ID（如 {@code gpt-4o-mini}、{@code qwen3-embedding-0.6b}）。
     */
    @Schema(description = "模型标识 ID", example = "gpt-4o-mini")
    private String id;

    /**
     * 上游返回的模型归属方标识（可为空）。
     */
    @Schema(description = "上游返回的模型归属方标识（可为空）", example = "openai")
    private String ownedBy;

    /**
     * 智能推断的模型用途：CHAT / EMBEDDING / RERANK。
     */
    @Schema(description = "智能推断的模型用途：CHAT / EMBEDDING / RERANK", example = "CHAT", allowableValues = {"CHAT", "EMBEDDING", "RERANK"})
    private String suggestedType;

    /**
     * 智能推断是否支持推理思考过程折叠。
     */
    @Schema(description = "智能推断是否支持推理思考过程折叠", example = "false")
    private boolean suggestedReasoning;

    /**
     * 命中 models.dev 元数据库缓存的上下文窗口长度（Token 数，未命中时为空）。
     */
    @Schema(description = "命中 models.dev 元数据库缓存的上下文窗口长度（Token 数，未命中时为空）", example = "128000")
    private Integer contextWindow;

    /**
     * 命中 models.dev 元数据库缓存的最大输出 Token 数（未命中时为空）。
     */
    @Schema(description = "命中 models.dev 元数据库缓存的最大输出 Token 数（未命中时为空）", example = "16384")
    private Integer maxTokens;

    /**
     * 命中 models.dev 元数据库缓存的官方展示名称（未命中时为空）。
     */
    @Schema(description = "命中 models.dev 元数据库缓存的官方展示名称（未命中时为空）", example = "GPT-4o mini")
    private String catalogName;

    /**
     * 是否命中了本地 models.dev 元数据库缓存。
     */
    @Schema(description = "是否命中了本地 models.dev 元数据库缓存", example = "true")
    private boolean catalogMatched;
}
