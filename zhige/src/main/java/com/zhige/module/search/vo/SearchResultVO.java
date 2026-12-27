package com.zhige.module.search.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SearchResultVO {

    private String query;
    private long total;
    private int page;
    private int size;
    private List<SearchHitVO> hits;

    public static SearchResultVO empty(String query, int page, int size) {
        return SearchResultVO.builder()
                .query(query == null ? "" : query)
                .total(0L)
                .page(page)
                .size(size)
                .hits(List.of())
                .build();
    }
}
