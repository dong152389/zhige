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
 * 文档历史版本快照实体（对应表 `doc_version`），每次发布时记录不可变正文快照。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("doc_version")
public class DocVersion {

    /**
     * 版本快照雪花主键 ID。
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 所属文档节点 ID。
     */
    @TableField("doc_id")
    private Long docId;

    /**
     * 文档内单调递增的版本号。
     */
    @TableField("version_no")
    private Integer versionNo;

    /**
     * 发布时刻的文档标题快照。
     */
    private String title;

    /**
     * 发布时刻的 Markdown 正文快照。
     */
    private String content;

    /**
     * 发布时填写的变更备注。
     */
    @TableField("change_log")
    private String changeLog;

    /**
     * 触发本次发布的操作人用户 ID。
     */
    @TableField("creator_id")
    private Long creatorId;

    /**
     * 快照创建时间。
     */
    @TableField("created_at")
    private LocalDateTime createdAt;
}
