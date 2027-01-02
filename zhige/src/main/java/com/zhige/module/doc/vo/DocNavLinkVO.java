package com.zhige.module.doc.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 文档阅读页上一篇/下一篇导航链接视图对象。
 */
@Schema(description = "文档阅读页上一篇或下一篇导航链接视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DocNavLinkVO {

    /**
     * 目标文档 ID（字符串序列化，避免前端雪花 ID 精度丢失）。
     */
    @Schema(description = "目标文档 ID（字符串序列化）", example = "1880000000000000202")
    private String id;

    /**
     * 目标文档路径标识（slug）。
     */
    @Schema(description = "目标文档路径标识（slug）", example = "mybatis-plus-tips")
    private String slug;

    /**
     * 目标文档标题。
     */
    @Schema(description = "目标文档标题", example = "MyBatis-Plus 实用技巧")
    private String title;
}
