package com.zhige.module.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * AI 模型配置实体，对应数据库 {@code ai_model_config} 表。
 * <p>
 * 支持 CHAT / EMBEDDING / RERANK 三类模型的多配置管理，API Key 始终以 AES-GCM 密文存储。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("ai_model_config")
public class AiModelConfig {

    /**
     * 主键雪花 ID。
     */
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 配置展示名称。
     */
    private String name;

    /**
     * 模型用途：CHAT / EMBEDDING / RERANK。
     */
    @TableField("model_type")
    private String modelType;

    /**
     * 供应商标识。
     */
    private String provider;

    /**
     * OpenAI 兼容接口根地址。
     */
    @TableField("base_url")
    private String baseUrl;

    /**
     * AES-GCM 加密后的 API Key 密文。
     */
    @TableField("api_key_encrypted")
    private String apiKeyEncrypted;

    /**
     * 脱敏展示后的 API Key。
     */
    @TableField("api_key_masked")
    private String apiKeyMasked;

    /**
     * 模型标识名称。
     */
    @TableField("model_name")
    private String modelName;

    /**
     * Embedding 向量维度（仅 EMBEDDING 类型有效）。
     */
    private Integer dimensions;

    /**
     * 单次最大输出 Token 数。
     */
    @TableField("max_tokens")
    private Integer maxTokens;

    /**
     * 默认采样温度。
     */
    private BigDecimal temperature;

    /**
     * 是否为支持思考过程折叠的推理模型。
     */
    @TableField("supports_reasoning")
    private Boolean supportsReasoning;

    /**
     * 是否启用。
     */
    private Boolean enabled;

    /**
     * 是否为同类型默认主模型。
     */
    @TableField("is_default")
    private Boolean isDefault;

    /**
     * 配置备注说明。
     */
    private String remark;

    /**
     * 创建时间。
     */
    @TableField("created_at")
    private LocalDateTime createdAt;

    /**
     * 最近更新时间。
     */
    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
