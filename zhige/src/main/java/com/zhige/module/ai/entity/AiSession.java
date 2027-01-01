package com.zhige.module.ai.entity;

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
 * AI 对话会话实体，对应数据库 {@code ai_session} 表。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("ai_session")
public class AiSession {

    /**
     * 会话雪花 ID。
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 所属用户 ID。
     */
    @TableField("user_id")
    private Long userId;

    /**
     * 会话标题。
     */
    private String title;

    /**
     * 问答范围：DOC / ALL。
     */
    @TableField("scope_type")
    private String scopeType;

    /**
     * 绑定文档 ID（scope_type=DOC 时有效）。
     */
    @TableField("doc_id")
    private Long docId;

    /**
     * 绑定文档 Slug 快照。
     */
    @TableField("doc_slug")
    private String docSlug;

    /**
     * 绑定文档标题快照。
     */
    @TableField("doc_title")
    private String docTitle;

    /**
     * 首选对话模型配置 ID。
     */
    @TableField("model_config_id")
    private Long modelConfigId;

    /**
     * 是否仅基于知识库回答。
     */
    @TableField("strict_kb_only")
    private Boolean strictKbOnly;

    /**
     * 最后消息活跃时间。
     */
    @TableField("last_message_at")
    private LocalDateTime lastMessageAt;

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
