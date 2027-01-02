package com.zhige.module.site.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 文章分类或标签的聚合计数视图对象。
 */
@Schema(description = "文章分类或标签聚合计数视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TaxonomyCountVO {

    /**
     * 分类或标签名称。
     */
    @Schema(description = "分类或标签名称", example = "Spring Boot")
    private String name;

    /**
     * 关联的已发布可见文档数量。
     */
    @Schema(description = "关联的已发布可见文档数量", example = "8")
    private int count;
}
