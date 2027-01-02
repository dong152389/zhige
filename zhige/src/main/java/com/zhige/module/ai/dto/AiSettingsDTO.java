package com.zhige.module.ai.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 管理后台 AI 全局策略与限流配置 DTO（同时用于 GET 响应与 PUT 请求）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "管理后台 AI 全局策略与限流配置（同时用于 GET 响应与 PUT 请求）")
public class AiSettingsDTO {

    /**
     * 是否启用门户 AI 知识库问答。
     */
    @Schema(description = "是否启用门户 AI 知识库问答", example = "true", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private boolean enabled;

    /**
     * 附加系统提示词指令（不超过 500 字）。
     */
    @Schema(description = "附加系统提示词指令（不超过 500 个字符）", example = "回答请保持简洁并优先引用站内笔记", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 500, message = "附加系统提示词不能超过 500 个字符")
    private String extraSystemPrompt;

    /**
     * 知识库混合检索返回的最大分块数。
     */
    @Schema(description = "知识库混合检索返回的最大分块数（1–20）", example = "6")
    @Min(value = 1, message = "topK 需在 1 到 20 之间")
    @Max(value = 20, message = "topK 需在 1 到 20 之间")
    private int topK;

    /**
     * 向量检索最低相似度阈值。
     */
    @Schema(description = "向量检索最低相似度阈值（0.0–1.0）", example = "0.25", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @DecimalMin(value = "0.0", message = "最低相似度需在 0 到 1 之间")
    @DecimalMax(value = "1.0", message = "最低相似度需在 0 到 1 之间")
    private double minSimilarity;

    /**
     * Agent 全库问答最大工具调用步数。
     */
    @Schema(description = "Agent 全库问答最大工具调用步数（1–10）", example = "4")
    @Min(value = 1, message = "Agent 最大步数需在 1 到 10 之间")
    @Max(value = 10, message = "Agent 最大步数需在 1 到 10 之间")
    private int maxAgentSteps;

    /**
     * 当前文章模式直接注入全文的最大字符阈值。
     */
    @Schema(description = "当前文章模式直接注入全文的最大字符阈值（1000–100000）", example = "12000")
    @Min(value = 1000, message = "单篇直喂字符阈值需在 1000 到 100000 之间")
    @Max(value = 100000, message = "单篇直喂字符阈值需在 1000 到 100000 之间")
    private int directDocMaxChars;

    /**
     * 是否开启全库多轮追问指代消解改写。
     */
    @Schema(description = "是否开启全库多轮追问指代消解改写", example = "true", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private boolean enableQueryRewrite;

    /**
     * 普通用户每分钟最大提问次数。
     */
    @Schema(description = "普通用户每分钟最大提问次数（1–120）", example = "10")
    @Min(value = 1, message = "每分钟限流次数需在 1 到 120 之间")
    @Max(value = 120, message = "每分钟限流次数需在 1 到 120 之间")
    private int userRateLimitPerMinute;

    /**
     * 普通用户每日最大提问次数。
     */
    @Schema(description = "普通用户每日最大提问次数（1–10000）", example = "100")
    @Min(value = 1, message = "每日限流次数需在 1 到 10000 之间")
    @Max(value = 10000, message = "每日限流次数需在 1 到 10000 之间")
    private int userRateLimitPerDay;

    /**
     * 管理员是否豁免提问频率限流。
     */
    @Schema(description = "管理员是否豁免提问频率限流", example = "true", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private boolean adminExemptRateLimit;

    /**
     * Embedding 向量接口每分钟最大请求数（RPM，用于批量索引节流防 429）。
     */
    @Schema(description = "Embedding 向量接口每分钟最大请求数（RPM，1–600，用于批量索引节流防 429）", example = "8", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Min(value = 1, message = "向量模型 RPM 上限需在 1 到 600 之间")
    @Max(value = 600, message = "向量模型 RPM 上限需在 1 到 600 之间")
    private Integer embeddingRpm;
}
