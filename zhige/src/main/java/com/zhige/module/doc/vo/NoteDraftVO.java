package com.zhige.module.doc.vo;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.entity.DocContent;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.service.DocTaxonomyUtils;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NoteDraftVO {

    private String id;
    private String slug;
    private String title;
    private String visibility;
    private String category;
    private List<String> tags;
    private String draftContent;
    private String publishedContent;
    @JsonProperty("isPublished")
    private boolean isPublished;
    private boolean hasUnpublishedChanges;
    private int currentVersionNo;
    private int wordCount;
    private LocalDateTime lastPublishedAt;
    private LocalDateTime updatedAt;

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
