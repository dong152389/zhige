package com.zhige.module.ai.vo;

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
public record AiStreamDoneVO(
        String sessionId,
        String userMessageId,
        String assistantMessageId,
        String modelName,
        int promptTokens,
        int completionTokens,
        int totalTokens,
        String status
) {
}
