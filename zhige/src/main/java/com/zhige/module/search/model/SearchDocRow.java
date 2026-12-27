package com.zhige.module.search.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SearchDocRow {

    private Long docId;
    private Long bookId;
    private String ownerUsername;
    private String bookSlug;
    private String bookName;
    private String docSlug;
    private String title;
    private String publishedContent;
    private LocalDateTime updatedAt;
}
