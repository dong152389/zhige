package com.zhige.module.search.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 单条全文检索命中结果视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SearchHitVO {

    private String docId;
    private String slug;
    private String title;
    private String snippet;
    private String visibility;
    private LocalDateTime updatedAt;
}
