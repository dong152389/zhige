package com.zhige.module.ai.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * AI 模型连通性测试结果视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "AI 模型连通性测试结果视图对象")
public class AiModelTestResultVO {

    /**
     * 连通性测试是否成功。
     */
    @Schema(description = "连通性测试是否成功", example = "true")
    private boolean success;

    /**
     * 本次测试响应耗时（毫秒）。
     */
    @Schema(description = "本次测试响应耗时（毫秒）", example = "428")
    private long latencyMs;

    /**
     * 测试结果提示信息。
     */
    @Schema(description = "测试结果提示信息", example = "连通性测试成功")
    private String message;

    /**
     * 返回的向量维度（仅 EMBEDDING 模型测试时有值）。
     */
    @Schema(description = "返回的向量维度（仅 EMBEDDING 模型测试时有值）", example = "1536")
    private Integer dimensions;

    /**
     * 对话模型返回文本预览（仅 CHAT 模型测试时有值）。
     */
    @Schema(description = "对话模型返回文本预览（仅 CHAT 模型测试时有值）", example = "连接正常")
    private String replyPreview;
}
