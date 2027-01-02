package com.zhige.module.ai.vo;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * SSE 对话结束事件载荷。
 *
 * @param sessionId          会话 ID
 * @param userMessageId      用户消息 ID
 * @param assistantMessageId 助手消息 ID
 * @param modelName          实际使用的模型名称
 * @param promptTokens       输入 Token 数
 * @param completionTokens   输出 Token 数
 * @param totalTokens        总 Token 数
 * @param status             最终消息状态（COMPLETED / STOPPED）
 */
@Schema(description = "SSE 对话结束事件载荷")
public record AiStreamDoneVO(
        @Schema(description = "会话 ID", example = "1890000000000000100")
        String sessionId,
        @Schema(description = "用户消息 ID", example = "1890000000000000300")
        String userMessageId,
        @Schema(description = "助手消息 ID", example = "1890000000000000301")
        String assistantMessageId,
        @Schema(description = "实际使用的模型名称", example = "deepseek-chat")
        String modelName,
        @Schema(description = "输入 Prompt Token 数", example = "1240")
        int promptTokens,
        @Schema(description = "输出 Completion Token 数", example = "380")
        int completionTokens,
        @Schema(description = "总 Token 消耗数", example = "1620")
        int totalTokens,
        @Schema(description = "最终消息状态：COMPLETED（已完成）/ STOPPED（已停止）", example = "COMPLETED", allowableValues = {"COMPLETED", "STOPPED"})
        String status
) {
}
