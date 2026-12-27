package com.zhige.module.doc.vo;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.zhige.module.doc.entity.DocContent;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.kb.entity.KbBook;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DocDraftVO {

    private String id;
    private String bookId;
    private String bookName;
    private String bookSlug;
    private String ownerUsername;
    private String slug;
    private String title;
    private String draftContent;
    private String publishedContent;
    @JsonProperty("isPublished")
    private boolean isPublished;
    private boolean hasUnpublishedChanges;
    private int currentVersionNo;
    private int wordCount;
    private LocalDateTime lastPublishedAt;
    private LocalDateTime updatedAt;

    public static DocDraftVO of(DocNode node, DocContent content, KbBook book, String ownerUsername) {
        LocalDateTime updatedAt = content.getUpdatedAt() != null ? content.getUpdatedAt() : node.getUpdatedAt();
        return DocDraftVO.builder()
                .id(node.getId() == null ? null : String.valueOf(node.getId()))
                .bookId(node.getBookId() == null ? null : String.valueOf(node.getBookId()))
                .bookName(book.getName())
                .bookSlug(book.getSlug())
                .ownerUsername(ownerUsername == null ? "" : ownerUsername)
                .slug(node.getSlug())
                .title(node.getTitle())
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
