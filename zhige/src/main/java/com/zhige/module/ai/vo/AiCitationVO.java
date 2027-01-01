package com.zhige.module.ai.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * AI 回答引用来源片段视图对象（统一支持站内知识库笔记与 Tavily 联网网页来源）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiCitationVO {

    /**
     * 引用来源类型：{@code NOTE}（站内笔记，旧数据为空时默认视为站内笔记）或 {@code WEB}（联网网页）。
     */
    private String sourceType;

    private String docId;
    private String docSlug;
    private String docTitle;
    private String headingId;
    private String headingPath;

    /**
     * 联网网页引用对应的外部访问链接（仅 {@code WEB} 类型有值）。
     */
    private String url;

    private String snippet;
    private Double score;
}
