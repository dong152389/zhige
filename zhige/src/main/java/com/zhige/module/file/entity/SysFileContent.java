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
 * 数据库存储模式的二进制文件内容实体，对应数据库 {@code sys_file_content} 表。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("sys_file_content")
public class SysFileContent {

    /**
     * 记录主键 ID。
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 所属文件存储配置 ID。
     */
    @TableField("config_id")
    private Long configId;

    /**
     * 文件相对存储路径。
     */
    private String path;

    /**
     * 文件二进制字节内容。
     */
    private byte[] content;

    /**
     * 创建时间。
     */
    @TableField("created_at")
    private LocalDateTime createdAt;
}
