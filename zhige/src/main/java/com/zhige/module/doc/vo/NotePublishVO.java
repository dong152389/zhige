package com.zhige.module.doc.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 文档发布操作返回视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NotePublishVO {

    /**
     * 文档节点 ID（字符串序列化）。
     */
    private String id;

    /**
     * 文档路径标识（slug）。
     */
    private String slug;

    /**
     * 本次发布生成的新版本号。
     */
    private int versionNo;

    /**
     * 发布正文的统计字数。
     */
    private int wordCount;

    /**
     * 发布正文提取的纯文本摘要。
     */
    private String excerpt;

    /**
     * 本次发布时间。
     */
    private LocalDateTime lastPublishedAt;

    /**
     * 发布时提取并落库的 TOC 大纲列表。
     */
    private List<TocItemVO> publishedToc;
}
