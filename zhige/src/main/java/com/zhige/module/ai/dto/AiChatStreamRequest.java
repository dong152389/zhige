package com.zhige.module.ai.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 发起流式 AI 知识库问答请求参数。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiChatStreamRequest {

    /**
     * 已有会话 ID；为空时自动创建新会话。
     */
    private String sessionId;

    /**
     * 问答作用域：DOC 或 ALL。
     */
    private String scopeType;

    /**
     * 当前文章模式绑定的文档 ID。
     */
    private String docId;

    /**
     * 指定使用的 Chat 模型配置 ID。
     */
    private String modelConfigId;

    /**
     * 是否仅基于知识库内容作答。
     */
    private Boolean strictKbOnly;

    /**
     * 用户本轮提问内容。
     */
    @NotBlank(message = "提问内容不能为空")
    @Size(max = 4000, message = "单次提问不能超过 4000 个字符")
    private String message;

    /**
     * 可选：待重新生成的助手消息 ID（或触发重新生成最近一轮问答）。
     */
    private String regenerateMessageId;
}
