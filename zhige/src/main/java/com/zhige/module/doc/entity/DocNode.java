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

/**
 * 目录树节点实体（对应表 `doc_node`），承载文档、分组与外链的元数据及层级关系。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("doc_node")
public class DocNode {

    /**
     * 节点雪花主键 ID。
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 父节点 ID（顶层根节点为 0）。
     */
    @TableField("parent_id")
    private Long parentId;

    /**
     * 节点类型（DOC、GROUP 或 LINK）。
     */
    @TableField("node_type")
    private String nodeType;

    /**
     * 节点唯一路径标识（slug）。
     */
    private String slug;

    /**
     * 节点标题。
     */
    private String title;

    /**
     * 外链节点的跳转地址（仅 LINK 类型有值）。
     */
    @TableField("external_url")
    private String externalUrl;

    /**
     * 节点可见性（PUBLIC 或 PRIVATE）。
     */
    private String visibility;

    /**
     * 文章分类名称（仅 DOC 类型使用）。
     */
    private String category;

    /**
     * 文章标签逗号分隔字符串（仅 DOC 类型使用）。
     */
    private String tags;

    /**
     * 同级节点排序序号（升序排列）。
     */
    @TableField("sort_order")
    private Integer sortOrder;

    /**
     * 节点在目录树中的层级深度（从 1 开始，最大 4 级）。
     */
    private Integer depth;

    /**
     * 是否已至少发布过一次。
     */
    @TableField("is_published")
    private Boolean isPublished;

    /**
     * 草稿相对已发布版本是否存在未发布改动。
     */
    @TableField("has_unpublished_changes")
    private Boolean hasUnpublishedChanges;

    /**
     * 当前最新已发布版本号。
     */
    @TableField("current_version_no")
    private Integer currentVersionNo;

    /**
     * 已发布正文统计字数。
     */
    @TableField("word_count")
    private Integer wordCount;

    /**
     * 已发布正文提取的纯文本摘要。
     */
    private String excerpt;

    /**
     * 最近一次发布时间。
     */
    @TableField("last_published_at")
    private LocalDateTime lastPublishedAt;

    /**
     * 逻辑删除时间戳（毫秒；0 表示未删除）。
     */
    @TableField("deleted_ts")
    private Long deletedTs;

    /**
     * 逻辑删除来源（DIRECT 主动删除，CASCADE 父级连带删除）。
     */
    @TableField("delete_source")
    private String deleteSource;

    /**
     * 记录创建时间。
     */
    @TableField("created_at")
    private LocalDateTime createdAt;

    /**
     * 记录最近更新时间。
     */
    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
