package com.zhige.module.search.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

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
