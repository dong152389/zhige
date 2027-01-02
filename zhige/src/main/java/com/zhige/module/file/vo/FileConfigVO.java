package com.zhige.module.file.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 文件存储配置展示视图对象。
 */
@Schema(description = "文件存储配置展示视图对象")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FileConfigVO {

    /**
     * 配置主键 ID（序列化为字符串避免前端大整数精度丢失）。
     */
    @Schema(description = "配置主键 ID（字符串序列化）", example = "1880000000000000801")
    private String id;

    /**
     * 配置名称。
     */
    @Schema(description = "配置名称", example = "默认本地存储")
    private String name;

    /**
     * 存储器类型数值编码（1=DB, 10=LOCAL, 11=FTP, 12=SFTP, 20=S3）。
     */
    @Schema(description = "存储器类型数值编码（1=DB, 10=LOCAL, 11=FTP, 12=SFTP, 20=S3）", example = "10")
    private Integer storage;

    /**
     * 存储器类型英文代码（DB / LOCAL / FTP / SFTP / S3）。
     */
    @Schema(description = "存储器类型英文代码（DB / LOCAL / FTP / SFTP / S3）", example = "LOCAL")
    private String storageCode;

    /**
     * 存储器类型中文名称。
     */
    @Schema(description = "存储器类型中文名称", example = "本地磁盘存储")
    private String storageLabel;

    /**
     * 备注说明。
     */
    @Schema(description = "备注说明", example = "本地开发默认存储器")
    private String remark;

    /**
     * 是否为当前生效的主配置。
     */
    @Schema(description = "是否为当前生效的主配置", example = "true")
    private Boolean master;

    /**
     * 存储器具体配置参数键值映射。
     */
    @Schema(description = "存储器具体配置参数键值映射")
    private Map<String, Object> config;

    /**
     * 创建时间。
     */
    @Schema(description = "创建时间", example = "2026-01-15T10:30:00")
    private LocalDateTime createdAt;

    /**
     * 最近更新时间。
     */
    @Schema(description = "最近更新时间", example = "2026-01-15T10:35:00")
    private LocalDateTime updatedAt;
}
