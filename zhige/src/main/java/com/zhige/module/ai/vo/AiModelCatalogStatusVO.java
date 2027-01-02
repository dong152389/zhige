package com.zhige.module.ai.vo;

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
public class AiModelCatalogStatusVO {

    /**
     * 是否启用模型元数据库同步。
     */
    private boolean enabled;

    /**
     * 当前是否正在后台执行同步任务。
     */
    private boolean syncing;

    /**
     * 本地内存缓存是否已就绪（至少收录 1 条模型记录）。
     */
    private boolean ready;

    /**
     * 当前缓存收录的唯一模型数量。
     */
    private int modelCount;

    /**
     * 当前缓存覆盖的供应商数量。
     */
    private int providerCount;

    /**
     * 远端元数据 JSON 数据源地址。
     */
    private String sourceUrl;

    /**
     * 最近一次成功同步时间。
     */
    private LocalDateTime syncedAt;

    /**
     * 最近一次同步失败的错误摘要（成功时为空字符串）。
     */
    private String lastError;
}
