package com.zhige.module.search.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 全文检索分页响应视图对象。
 */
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

    /**
     * 构造空检索结果分页对象。
     *
     * @param query 检索关键词（为空时回退为空字符串）
     * @param page  当前页码
     * @param size  每页条数
     * @return 总数为 0 且命中列表为空的检索结果对象
     */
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
