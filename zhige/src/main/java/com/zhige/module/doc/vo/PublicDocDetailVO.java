package com.zhige.module.doc.vo;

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
public class PublicDocDetailVO {

    private String id;
    private String bookId;
    private String slug;
    private String title;
    private String content;
    @Builder.Default
    private List<TocItemVO> toc = new ArrayList<>();
    private int wordCount;
    private int currentVersionNo;
    private LocalDateTime lastPublishedAt;
    private LocalDateTime updatedAt;
    @Builder.Default
    private List<DocBreadcrumbVO> breadcrumbs = new ArrayList<>();
    private DocNavLinkVO prevDoc;
    private DocNavLinkVO nextDoc;
}
