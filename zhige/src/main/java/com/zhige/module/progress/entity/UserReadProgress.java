package com.zhige.module.progress.entity;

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
 * 用户文档阅读进度实体，对应数据库 {@code user_read_progress} 表。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("user_read_progress")
public class UserReadProgress {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    @TableField("user_id")
    private Long userId;

    @TableField("doc_id")
    private Long docId;

    @TableField("progress_percent")
    private Integer progressPercent;

    @TableField("last_heading_id")
    private String lastHeadingId;

    @TableField("read_count")
    private Integer readCount;

    @TableField("last_read_at")
    private LocalDateTime lastReadAt;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
