package com.zhige.module.doc.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 文档阅读页面包屑导航项视图对象。
 */
@Schema(description = "文档阅读页面包屑导航项视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DocBreadcrumbVO {

    /**
     * 面包屑节点标题。
     */
    @Schema(description = "面包屑节点标题", example = "后端架构")
    private String title;

    /**
     * 面包屑节点路径标识（slug）。
     */
    @Schema(description = "面包屑节点路径标识（slug）", example = "backend-architecture")
    private String slug;

    /**
     * 当前节点是否可点击阅读（仅对当前访客可见的 DOC 节点为 {@code true}）。
     */
    @Schema(description = "当前节点是否可点击阅读（仅对当前访客可见的 DOC 节点为 true）", example = "false")
    private boolean readable;
}
