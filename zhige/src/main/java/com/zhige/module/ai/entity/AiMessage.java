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
 * AI 对话消息记录实体，对应数据库 {@code ai_message} 表。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("ai_message")
public class AiMessage {

    /**
     * 消息雪花 ID。
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 所属会话 ID。
     */
    @TableField("session_id")
    private Long sessionId;

    /**
     * 所属用户 ID。
     */
    @TableField("user_id")
    private Long userId;

    /**
     * 消息角色：USER / ASSISTANT。
     */
    private String role;

    /**
     * 消息 Markdown 正文内容。
     */
    private String content;

    /**
     * 推理模型思考过程文本。
     */
    @TableField("reasoning_content")
    private String reasoningContent;

    /**
     * 引用来源列表 JSON。
     */
    @TableField("citations_json")
    private String citationsJson;

    /**
     * Agent 工具调用步骤 JSON。
     */
    @TableField("tool_steps_json")
    private String toolStepsJson;

    /**
     * 实际使用的模型配置 ID。
     */
    @TableField("model_config_id")
    private Long modelConfigId;

    /**
     * 实际使用的模型名称快照。
     */
    @TableField("model_name")
    private String modelName;

    /**
     * 输入 Token 消耗。
     */
    @TableField("prompt_tokens")
    private Integer promptTokens;

    /**
     * 输出 Token 消耗。
     */
    @TableField("completion_tokens")
    private Integer completionTokens;

    /**
     * 总 Token 消耗。
     */
    @TableField("total_tokens")
    private Integer totalTokens;

    /**
     * 消息状态：COMPLETED / STOPPED / FAILED。
     */
    private String status;

    /**
     * 创建时间。
     */
    @TableField("created_at")
    private LocalDateTime createdAt;
}
