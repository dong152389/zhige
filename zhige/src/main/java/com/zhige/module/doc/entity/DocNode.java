package com.zhige.module.doc.entity;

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
@TableName("doc_node")
public class DocNode {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    @TableField("parent_id")
    private Long parentId;

    @TableField("node_type")
    private String nodeType;

    private String slug;

    private String title;

    @TableField("external_url")
    private String externalUrl;

    private String visibility;

    private String category;

    private String tags;

    @TableField("sort_order")
    private Integer sortOrder;

    private Integer depth;

    @TableField("is_published")
    private Boolean isPublished;

    @TableField("has_unpublished_changes")
    private Boolean hasUnpublishedChanges;

    @TableField("current_version_no")
    private Integer currentVersionNo;

    @TableField("word_count")
    private Integer wordCount;

    private String excerpt;

    @TableField("last_published_at")
    private LocalDateTime lastPublishedAt;

    @TableField("deleted_ts")
    private Long deletedTs;

    @TableField("delete_source")
    private String deleteSource;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
