package com.zhige.module.ai.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * AI 对话单条消息视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiMessageVO {

    private String id;
    private String sessionId;
    private String role;
    private String content;
    private String reasoningContent;
    private List<AiCitationVO> citations;
    private List<AiToolStepVO> toolSteps;
    private String modelConfigId;
    private String modelName;
    private int promptTokens;
    private int completionTokens;
    private int totalTokens;
    private String status;
    private LocalDateTime createdAt;
}
