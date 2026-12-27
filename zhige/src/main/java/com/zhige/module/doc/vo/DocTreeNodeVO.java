package com.zhige.module.doc.vo;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.zhige.module.doc.entity.DocNode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DocTreeNodeVO {

    private String id;
    private String bookId;
    private String parentId;
    private String nodeType;
    private String slug;
    private String title;
    private String externalUrl;
    private int sortOrder;
    private int depth;
    @JsonProperty("isPublished")
    private boolean isPublished;
    private boolean hasUnpublishedChanges;
    private int currentVersionNo;
    private int wordCount;
    private LocalDateTime lastPublishedAt;
    private LocalDateTime updatedAt;
    @Builder.Default
    private List<DocTreeNodeVO> children = new ArrayList<>();

    public static DocTreeNodeVO fromEntity(DocNode node) {
        return DocTreeNodeVO.builder()
                .id(node.getId() == null ? null : String.valueOf(node.getId()))
                .bookId(node.getBookId() == null ? null : String.valueOf(node.getBookId()))
                .parentId(node.getParentId() == null ? "0" : String.valueOf(node.getParentId()))
                .nodeType(node.getNodeType())
                .slug(node.getSlug())
                .title(node.getTitle())
                .externalUrl(node.getExternalUrl())
                .sortOrder(node.getSortOrder() == null ? 0 : node.getSortOrder())
                .depth(node.getDepth() == null ? 1 : node.getDepth())
                .isPublished(Boolean.TRUE.equals(node.getIsPublished()))
                .hasUnpublishedChanges(Boolean.TRUE.equals(node.getHasUnpublishedChanges()))
                .currentVersionNo(node.getCurrentVersionNo() == null ? 0 : node.getCurrentVersionNo())
                .wordCount(node.getWordCount() == null ? 0 : node.getWordCount())
                .lastPublishedAt(node.getLastPublishedAt())
                .updatedAt(node.getUpdatedAt())
                .children(new ArrayList<>())
                .build();
    }
}
