package com.zhige.module.file.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 文件存储配置实体，对应数据库 {@code sys_file_config} 表。
 * <p>
 * 支持站长在页面维护多套文件存储方案（DB / LOCAL / FTP / SFTP / S3），并通过 {@code master} 标识当前生效的主配置。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("sys_file_config")
public class SysFileConfig {

    /**
     * 配置主键 ID。
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 配置名称。
     */
    private String name;

    /**
     * 存储器类型编码（对应 {@link com.zhige.module.file.enums.FileStorageEnum#getStorage()}）。
     */
    private Integer storage;

    /**
     * 备注说明。
     */
    private String remark;

    /**
     * 是否为主配置（上传默认使用主配置）。
     */
    private Boolean master;

    /**
     * 存储器具体参数 JSON 字符串。
     */
    @TableField("config_json")
    private String configJson;

    /**
     * 创建时间。
     */
    @TableField("created_at")
    private LocalDateTime createdAt;

    /**
     * 更新时间。
     */
    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
