package com.zhige.module.ai.dto;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 创建 AI 对话会话请求参数。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateAiSessionRequest {

    /**
     * 可选会话标题。
     */
    @Size(max = 128, message = "会话标题不能超过 128 个字符")
    private String title;

    /**
     * 问答作用域：DOC 或 ALL。
     */
    private String scopeType;

    /**
     * 绑定文档 ID（字符串形式传递雪花主键）。
     */
    private String docId;

    /**
     * 首选 Chat 模型配置 ID。
     */
    private String modelConfigId;

    /**
     * 是否仅基于知识库回答。
     */
    private Boolean strictKbOnly;
}
