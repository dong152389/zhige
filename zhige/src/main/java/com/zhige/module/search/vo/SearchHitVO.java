package com.zhige.module.search.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SearchHitVO {

    private String docId;
    private String bookId;
    private String ownerUsername;
    private String bookSlug;
    private String bookName;
    private String docSlug;
    private String title;
    private String snippet;
    private LocalDateTime updatedAt;
}
