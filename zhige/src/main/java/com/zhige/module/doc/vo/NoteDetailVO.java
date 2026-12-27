package com.zhige.module.doc.vo;

import com.fasterxml.jackson.annotation.JsonProperty;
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
public class NoteDetailVO {

    private String id;
    private String slug;
    private String title;
    private String content;
    private List<TocItemVO> toc;
    private String visibility;
    private String category;
    private List<String> tags;
    @JsonProperty("isPublished")
    private boolean isPublished;
    private boolean hasUnpublishedChanges;
    private int currentVersionNo;
    private int wordCount;
    private String excerpt;
    private LocalDateTime lastPublishedAt;
    private LocalDateTime updatedAt;
    private List<DocBreadcrumbVO> breadcrumbs;
    private DocNavLinkVO prevDoc;
    private DocNavLinkVO nextDoc;
}
