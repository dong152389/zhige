package com.zhige.module.doc.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 编辑器分类与标签自动补全汇总视图对象。
 */
@Schema(description = "编辑器分类与标签自动补全汇总视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NoteTaxonomiesVO {

    /**
     * 已使用过的全部分类名称列表（去重排序）。
     */
    @Schema(description = "已使用过的全部分类名称列表（去重排序）")
    private List<String> categories;

    /**
     * 已使用过的全部标签名称列表（去重排序）。
     */
    @Schema(description = "已使用过的全部标签名称列表（去重排序）")
    private List<String> tags;
}
