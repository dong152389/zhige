package com.zhige.module.doc.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 文档阅读页上一篇/下一篇导航链接视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DocNavLinkVO {

    /**
     * 目标文档 ID（字符串序列化，避免前端雪花 ID 精度丢失）。
     */
    private String id;

    /**
     * 目标文档路径标识（slug）。
     */
    private String slug;

    /**
     * 目标文档标题。
     */
    private String title;
}
