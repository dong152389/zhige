package com.zhige.module.doc.vo;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.service.DocTaxonomyUtils;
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
public class NoteTreeNodeVO {

    private String id;
    private String parentId;
    private String nodeType;
    private String slug;
    private String title;
    private String externalUrl;
    private String visibility;
    private String category;
    @Builder.Default
    private List<String> tags = new ArrayList<>();
    private int sortOrder;
    private int depth;
    @JsonProperty("isPublished")
    private boolean isPublished;
    private boolean hasUnpublishedChanges;
    private int currentVersionNo;
    private int wordCount;
    private boolean readable;
    private LocalDateTime lastPublishedAt;
    private LocalDateTime updatedAt;
    @Builder.Default
    private List<NoteTreeNodeVO> children = new ArrayList<>();

    public static NoteTreeNodeVO fromEntity(DocNode node, boolean readable) {
        String visibility = node.getVisibility() == null ? DocConstants.VISIBILITY_PUBLIC : node.getVisibility();
        return NoteTreeNodeVO.builder()
                .id(node.getId() == null ? null : String.valueOf(node.getId()))
                .parentId(node.getParentId() == null ? "0" : String.valueOf(node.getParentId()))
                .nodeType(node.getNodeType())
                .slug(node.getSlug())
                .title(node.getTitle())
                .externalUrl(node.getExternalUrl())
                .visibility(visibility)
                .category(StrUtil.trimToEmpty(node.getCategory()))
                .tags(new ArrayList<>(DocTaxonomyUtils.parseTags(node.getTags())))
                .sortOrder(node.getSortOrder() == null ? 0 : node.getSortOrder())
                .depth(node.getDepth() == null ? 1 : node.getDepth())
                .isPublished(Boolean.TRUE.equals(node.getIsPublished()))
                .hasUnpublishedChanges(Boolean.TRUE.equals(node.getHasUnpublishedChanges()))
                .currentVersionNo(node.getCurrentVersionNo() == null ? 0 : node.getCurrentVersionNo())
                .wordCount(node.getWordCount() == null ? 0 : node.getWordCount())
                .readable(readable)
                .lastPublishedAt(node.getLastPublishedAt())
                .updatedAt(node.getUpdatedAt())
                .children(new ArrayList<>())
                .build();
    }
}
