package com.zhige.module.search.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 全文检索分页响应视图对象。
 */
@Schema(description = "全文检索分页响应视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SearchResultVO {

    /**
     * 检索关键词。
     */
    @Schema(description = "检索关键词", example = "Spring Boot 4")
    private String query;

    /**
     * 命中总记录数。
     */
    @Schema(description = "命中总记录数", example = "12")
    private long total;

    /**
     * 当前页码（从 1 开始）。
     */
    @Schema(description = "当前页码（从 1 开始）", example = "1")
    private int page;

    /**
     * 每页返回条数。
     */
    @Schema(description = "每页返回条数", example = "10")
    private int size;

    /**
     * 当前页命中结果列表。
     */
    @Schema(description = "当前页命中结果列表")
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
