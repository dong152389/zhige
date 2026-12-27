package com.zhige.module.kb.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("kb_book")
public class KbBook {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    @TableField("owner_id")
    private Long ownerId;

    private String slug;

    private String name;

    private String description;

    @TableField("cover_url")
    private String coverUrl;

    private String category;

    private String visibility;

    @TableField("show_in_plaza")
    private Boolean showInPlaza;

    @TableField("access_password_hash")
    private String accessPasswordHash;

    @TableField("password_version")
    private Integer passwordVersion;

    @TableField("is_featured")
    private Boolean isFeatured;

    @TableField("audit_status")
    private String auditStatus;

    @TableField("like_count")
    private Integer likeCount;

    @TableField("star_count")
    private Integer starCount;

    @TableField("view_count")
    private Long viewCount;

    @TableField("deleted_ts")
    private Long deletedTs;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
