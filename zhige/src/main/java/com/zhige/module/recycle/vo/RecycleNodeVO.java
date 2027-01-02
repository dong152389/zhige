package com.zhige.module.recycle.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 回收站条目展示视图对象。
 */
@Schema(description = "回收站条目展示视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecycleNodeVO {

    /**
     * 回收站条目节点 ID（字符串序列化）。
     */
    @Schema(description = "回收站条目节点 ID（字符串序列化）", example = "1880000000000000201")
    private String id;

    /**
     * 节点类型（DOC、GROUP 或 LINK）。
     */
    @Schema(description = "节点类型（DOC、GROUP 或 LINK）", example = "DOC")
    private String nodeType;

    /**
     * 节点标题。
     */
    @Schema(description = "节点标题", example = "旧版部署文档")
    private String title;

    /**
     * 节点路径标识（slug）。
     */
    @Schema(description = "节点路径标识（slug）", example = "legacy-deploy")
    private String slug;

    /**
     * 可见性设置（PUBLIC 或 PRIVATE）。
     */
    @Schema(description = "可见性设置（PUBLIC 或 PRIVATE）", example = "PUBLIC")
    private String visibility;

    /**
     * 同批次连带删除的子节点数量。
     */
    @Schema(description = "同批次连带删除的子节点数量", example = "3")
    private int childCount;

    /**
     * 移入回收站时间。
     */
    @Schema(description = "移入回收站时间", example = "2026-01-10T14:20:00")
    private LocalDateTime deletedAt;

    /**
     * 预计自动彻底清理时间。
     */
    @Schema(description = "预计自动彻底清理时间", example = "2026-02-09T14:20:00")
    private LocalDateTime expiresAt;
}
