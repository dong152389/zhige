package com.zhige.module.search.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * MySQL 兜底检索查询返回的文档行投影模型。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SearchDocRow {

    private Long docId;
    private String docSlug;
    private String title;
    private String visibility;
    private String publishedContent;
    private LocalDateTime updatedAt;
}
