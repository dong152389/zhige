package com.zhige.module.site.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 首页专题展板中的文档卡片视图对象。
 */
@Schema(description = "首页专题展板文档卡片视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ShowcaseDocVO {

    /**
     * 文档节点 ID（字符串序列化）。
     */
    @Schema(description = "文档节点 ID（字符串序列化）", example = "1880000000000000201")
    private String id;

    /**
     * 文档路径标识（slug）。
     */
    @Schema(description = "文档路径标识（slug）", example = "jdk-25-virtual-threads")
    private String slug;

    /**
     * 文档标题。
     */
    @Schema(description = "文档标题", example = "JDK 25 虚拟线程调优")
    private String title;

    /**
     * 文档纯文本摘要。
     */
    @Schema(description = "文档纯文本摘要", example = "深入分析高并发场景下虚拟线程的调度特征...")
    private String excerpt;

    /**
     * 文章分类名称。
     */
    @Schema(description = "文章分类名称", example = "Java")
    private String category;

    /**
     * 所属子分组节点 ID（字符串序列化）。
     */
    @Schema(description = "所属子分组节点 ID（字符串序列化）", example = "1880000000000000110")
    private String subGroupId;

    /**
     * 所属子分组标题。
     */
    @Schema(description = "所属子分组标题", example = "并发编程")
    private String subGroupTitle;

    /**
     * 文档统计字数。
     */
    @Schema(description = "文档统计字数", example = "1800")
    private int wordCount;

    /**
     * 最近一次发布时间。
     */
    @Schema(description = "最近一次发布时间", example = "2026-01-15T10:30:00")
    private LocalDateTime lastPublishedAt;
}
