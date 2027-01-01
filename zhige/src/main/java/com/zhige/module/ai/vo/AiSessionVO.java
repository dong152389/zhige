package com.zhige.module.ai.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * AI 对话会话概要视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiSessionVO {

    private String id;
    private String title;
    private String scopeType;
    private String docId;
    private String docSlug;
    private String docTitle;
    private String modelConfigId;
    private boolean strictKbOnly;
    private LocalDateTime lastMessageAt;
}
