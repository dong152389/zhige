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
    private String bookId;
    private String ownerId;
    private String ownerUsername;
    private String bookSlug;
    private String bookName;
    private String docSlug;
    private String title;
    private String plainText;
    private String visibility;
    private boolean showInPlaza;
    private String auditStatus;
    private long updatedAtTs;
}
