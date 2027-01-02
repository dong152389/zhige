package com.zhige.module.ai.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 按模型聚合的 Token 用量条目视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "按模型聚合的 Token 用量条目视图对象")
public class AiModelUsageItemVO {

    /**
     * 模型配置 ID（字符串形式传递雪花主键）。
     */
    @Schema(description = "模型配置 ID（字符串形式传递雪花主键）", example = "1890000000000000001")
    private String modelConfigId;

    /**
     * 模型标识名称。
     */
    @Schema(description = "模型标识名称", example = "deepseek-chat")
    private String modelName;

    /**
     * 供应商/协议标识。
     */
    @Schema(description = "供应商/协议标识", example = "deepseek")
    private String provider;

    /**
     * 模型用途：CHAT / EMBEDDING / RERANK。
     */
    @Schema(description = "模型用途：CHAT / EMBEDDING / RERANK", example = "CHAT", allowableValues = {"CHAT", "EMBEDDING", "RERANK"})
    private String modelType;

    /**
     * 统计周期内调用次数。
     */
    @Schema(description = "统计周期内调用次数", example = "128")
    private long requestCount;

    /**
     * 统计周期内输入 Prompt Token 总数。
     */
    @Schema(description = "统计周期内输入 Prompt Token 总数", example = "56000")
    private long promptTokens;

    /**
     * 统计周期内输出 Completion Token 总数。
     */
    @Schema(description = "统计周期内输出 Completion Token 总数", example = "18400")
    private long completionTokens;

    /**
     * 统计周期内消耗 Token 总数。
     */
    @Schema(description = "统计周期内消耗 Token 总数", example = "74400")
    private long totalTokens;
}
