package com.zhige.module.doc.vo;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.entity.DocContent;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.service.DocTaxonomyUtils;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 文档编辑态草稿视图对象，供原地 CodeMirror 6 编辑器加载与保存返回使用。
 */
@Schema(description = "文档编辑态草稿视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NoteDraftVO {

    /**
     * 文档节点 ID（字符串序列化）。
     */
    @Schema(description = "文档节点 ID（字符串序列化）", example = "1880000000000000201")
    private String id;

    /**
     * 文档路径标识（slug）。
     */
    @Schema(description = "文档路径标识（slug）", example = "spring-boot-4-guide")
    private String slug;

    /**
     * 文档标题。
     */
    @Schema(description = "文档标题", example = "Spring Boot 4 升级实践")
    private String title;

    /**
     * 文档可见性（PUBLIC 或 PRIVATE）。
     */
    @Schema(description = "文档可见性（PUBLIC 或 PRIVATE）", example = "PUBLIC")
    private String visibility;

    /**
     * 文章分类名称。
     */
    @Schema(description = "文章分类名称", example = "后端开发")
    private String category;

    /**
     * 文章标签列表。
     */
    @Schema(description = "文章标签列表")
    private List<String> tags;

    /**
     * 当前草稿 Markdown 正文。
     */
    @Schema(description = "当前草稿 Markdown 正文", example = "## 概览\n\n草稿内容...")
    private String draftContent;

    /**
     * 当前已发布的 Markdown 正文快照（未发布过时为 {@code null}）。
     */
    @Schema(description = "当前已发布的 Markdown 正文快照（未发布过时为 null）", example = "## 概览\n\n已发布内容...")
    private String publishedContent;

    /**
     * 是否已至少发布过一次。
     */
    @Schema(description = "是否已至少发布过一次", example = "true")
    @JsonProperty("isPublished")
    private boolean isPublished;

    /**
     * 是否存在尚未发布的草稿改动。
     */
    @Schema(description = "是否存在尚未发布的草稿改动", example = "true")
    private boolean hasUnpublishedChanges;

    /**
     * 当前最新已发布版本号。
     */
    @Schema(description = "当前最新已发布版本号", example = "3")
    private int currentVersionNo;

    /**
     * 当前已发布正文统计字数。
     */
    @Schema(description = "当前已发布正文统计字数", example = "2350")
    private int wordCount;

    /**
     * 最近一次发布时间。
     */
    @Schema(description = "最近一次发布时间", example = "2026-01-15T10:30:00")
    private LocalDateTime lastPublishedAt;

    /**
     * 草稿或节点的最近更新时间。
     */
    @Schema(description = "草稿或节点的最近更新时间", example = "2026-01-15T10:40:00")
    private LocalDateTime updatedAt;

    /**
     * 由节点元数据实体与正文内容实体组装草稿视图对象。
     *
     * @param node    目录节点实体
     * @param content 文档正文实体
     * @return 文档草稿视图对象
     */
    public static NoteDraftVO of(DocNode node, DocContent content) {
        LocalDateTime updatedAt = content.getUpdatedAt() != null ? content.getUpdatedAt() : node.getUpdatedAt();
        String visibility = node.getVisibility() == null ? DocConstants.VISIBILITY_PUBLIC : node.getVisibility();
        return NoteDraftVO.builder()
                .id(node.getId() == null ? null : String.valueOf(node.getId()))
                .slug(node.getSlug())
                .title(node.getTitle())
                .visibility(visibility)
                .category(StrUtil.trimToEmpty(node.getCategory()))
                .tags(DocTaxonomyUtils.parseTags(node.getTags()))
                .draftContent(content.getDraftContent() == null ? "" : content.getDraftContent())
                .publishedContent(content.getPublishedContent())
                .isPublished(Boolean.TRUE.equals(node.getIsPublished()))
                .hasUnpublishedChanges(Boolean.TRUE.equals(node.getHasUnpublishedChanges()))
                .currentVersionNo(node.getCurrentVersionNo() == null ? 0 : node.getCurrentVersionNo())
                .wordCount(node.getWordCount() == null ? 0 : node.getWordCount())
                .lastPublishedAt(node.getLastPublishedAt())
                .updatedAt(updatedAt)
                .build();
    }
}
