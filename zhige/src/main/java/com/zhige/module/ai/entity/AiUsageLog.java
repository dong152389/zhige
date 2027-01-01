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
 * AI Token 用量明细实体，对应数据库 {@code ai_usage_log} 表。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("ai_usage_log")
public class AiUsageLog {

    /**
     * 主键雪花 ID。
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 触发用户 ID（系统任务为 0）。
     */
    @TableField("user_id")
    private Long userId;

    /**
     * 调用场景编码。
     */
    private String scene;

    /**
     * 模型配置 ID。
     */
    @TableField("model_config_id")
    private Long modelConfigId;

    /**
     * 模型名称快照。
     */
    @TableField("model_name")
    private String modelName;

    /**
     * 输入 Token 数。
     */
    @TableField("prompt_tokens")
    private Integer promptTokens;

    /**
     * 输出 Token 数。
     */
    @TableField("completion_tokens")
    private Integer completionTokens;

    /**
     * 总 Token 数。
     */
    @TableField("total_tokens")
    private Integer totalTokens;

    /**
     * 调用发生时间。
     */
    @TableField("created_at")
    private LocalDateTime createdAt;
}
