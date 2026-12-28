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
 * 系统上传文件元数据实体，对应数据库 {@code sys_file} 表。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("sys_file")
public class SysFile {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    @TableField("config_id")
    private Long configId;

    @TableField("uploader_id")
    private Long uploaderId;

    @TableField("storage_type")
    private String storageType;

    @TableField("object_key")
    private String objectKey;

    @TableField("access_url")
    private String accessUrl;

    @TableField("original_name")
    private String originalName;

    @TableField("mime_type")
    private String mimeType;

    @TableField("size_bytes")
    private Long sizeBytes;

    private String sha256;

    @TableField("created_at")
    private LocalDateTime createdAt;
}
