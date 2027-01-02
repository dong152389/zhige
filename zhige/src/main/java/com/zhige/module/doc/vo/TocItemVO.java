package com.zhige.module.doc.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 文档右侧大纲（TOC）标题条目视图对象。
 */
@Schema(description = "文档右侧大纲（TOC）标题条目视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TocItemVO {

    /**
     * 标题对应的唯一锚点 ID。
     */
    @Schema(description = "标题对应的唯一锚点 ID", example = "heading-quick-start")
    private String id;

    /**
     * 清洗行内语法后的标题纯文本。
     */
    @Schema(description = "清洗行内语法后的标题纯文本", example = "快速开始")
    private String title;

    /**
     * 标题层级（2-4，分别对应 H2、H3、H4）。
     */
    @Schema(description = "标题层级（2-4，分别对应 H2、H3、H4）", example = "2")
    private int level;
}
