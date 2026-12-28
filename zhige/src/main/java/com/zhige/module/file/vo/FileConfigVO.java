package com.zhige.module.file.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 文件存储配置展示视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FileConfigVO {

    /**
     * 配置主键 ID（序列化为字符串避免前端大整数精度丢失）。
     */
    private String id;

    /**
     * 配置名称。
     */
    private String name;

    /**
     * 存储器类型数值编码（1=DB, 10=LOCAL, 11=FTP, 12=SFTP, 20=S3）。
     */
    private Integer storage;

    /**
     * 存储器类型英文代码（DB / LOCAL / FTP / SFTP / S3）。
     */
    private String storageCode;

    /**
     * 存储器类型中文名称。
     */
    private String storageLabel;

    /**
     * 备注说明。
     */
    private String remark;

    /**
     * 是否为当前生效的主配置。
     */
    private Boolean master;

    /**
     * 存储器具体配置参数键值映射。
     */
    private Map<String, Object> config;

    /**
     * 创建时间。
     */
    private LocalDateTime createdAt;

    /**
     * 最近更新时间。
     */
    private LocalDateTime updatedAt;
}
