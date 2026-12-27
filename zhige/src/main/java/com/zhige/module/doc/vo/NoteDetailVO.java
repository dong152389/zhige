package com.zhige.module.doc.vo;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 文档阅读页详情视图对象，承载正文、目录大纲、分类标签、面包屑及上下篇导航。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NoteDetailVO {

    /**
     * 文档节点 ID（字符串序列化）。
     */
    private String id;

    /**
     * 文档路径标识（slug）。
     */
    private String slug;

    /**
     * 文档标题。
     */
    private String title;

    /**
     * 文档正文 Markdown 内容（已发布文档返回发布内容，未发布草稿仅站长可见）。
     */
    private String content;

    /**
     * 文档右侧大纲（TOC）列表。
     */
    private List<TocItemVO> toc;

    /**
     * 文档可见性（PUBLIC 或 PRIVATE）。
     */
    private String visibility;

    /**
     * 文档分类名称。
     */
    private String category;

    /**
     * 文档标签列表。
     */
    private List<String> tags;

    /**
     * 是否已发布。
     */
    @JsonProperty("isPublished")
    private boolean isPublished;

    /**
     * 是否存在尚未发布的草稿改动。
     */
    private boolean hasUnpublishedChanges;

    /**
     * 当前最新已发布版本号。
     */
    private int currentVersionNo;

    /**
     * 文档字数统计。
     */
    private int wordCount;

    /**
     * 文档摘要文本。
     */
    private String excerpt;

    /**
     * 最近一次发布时间。
     */
    private LocalDateTime lastPublishedAt;

    /**
     * 节点记录最近更新时间。
     */
    private LocalDateTime updatedAt;

    /**
     * 顶部面包屑导航路径。
     */
    private List<DocBreadcrumbVO> breadcrumbs;

    /**
     * 上一篇可读文档导航链接。
     */
    private DocNavLinkVO prevDoc;

    /**
     * 下一篇可读文档导航链接。
     */
    private DocNavLinkVO nextDoc;
}
