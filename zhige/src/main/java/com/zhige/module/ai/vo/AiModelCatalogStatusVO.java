package com.zhige.module.ai.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 模型元数据库本地缓存与同步状态视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "模型元数据库本地缓存与同步状态视图对象")
public class AiModelCatalogStatusVO {

    /**
     * 是否启用模型元数据库同步。
     */
    @Schema(description = "是否启用模型元数据库同步", example = "true")
    private boolean enabled;

    /**
     * 当前是否正在后台执行同步任务。
     */
    @Schema(description = "当前是否正在后台执行同步任务", example = "false")
    private boolean syncing;

    /**
     * 本地内存缓存是否已就绪（至少收录 1 条模型记录）。
     */
    @Schema(description = "本地内存缓存是否已就绪（至少收录 1 条模型记录）", example = "true")
    private boolean ready;

    /**
     * 当前缓存收录的唯一模型数量。
     */
    @Schema(description = "当前缓存收录的唯一模型数量", example = "1520")
    private int modelCount;

    /**
     * 当前缓存覆盖的供应商数量。
     */
    @Schema(description = "当前缓存覆盖的供应商数量", example = "68")
    private int providerCount;

    /**
     * 远端元数据 JSON 数据源地址。
     */
    @Schema(description = "远端元数据 JSON 数据源地址", example = "https://models.dev/api.json")
    private String sourceUrl;

    /**
     * 最近一次成功同步时间。
     */
    @Schema(description = "最近一次成功同步时间", example = "2026-04-01T08:00:00")
    private LocalDateTime syncedAt;

    /**
     * 最近一次同步失败的错误摘要（成功时为空字符串）。
     */
    @Schema(description = "最近一次同步失败的错误摘要（成功时为空字符串）", example = "")
    private String lastError;
}
