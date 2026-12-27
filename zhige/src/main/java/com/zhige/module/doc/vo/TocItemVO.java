package com.zhige.module.doc.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 文档右侧大纲（TOC）标题条目视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TocItemVO {

    /**
     * 标题对应的唯一锚点 ID。
     */
    private String id;

    /**
     * 清洗行内语法后的标题纯文本。
     */
    private String title;

    /**
     * 标题层级（2-4，分别对应 H2、H3、H4）。
     */
    private int level;
}
