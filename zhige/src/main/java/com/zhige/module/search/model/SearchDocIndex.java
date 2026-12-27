package com.zhige.module.search.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 写入外部搜索引擎（如 Meilisearch）的文档索引数据模型。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SearchDocIndex {

    private String docId;
    private String docSlug;
    private String title;
    private String plainText;
    private String visibility;
    private boolean isPublished;
    private long updatedAtTs;
}
