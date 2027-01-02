package com.zhige.module.ai.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 渠道批量保存请求中的单个模型条目参数。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiChannelModelItemRequest {

    /**
     * 已有模型配置 ID；编辑保留既有模型时传入以维持会话与用量关联，新增模型时为空。
     */
    private Long id;

    /**
     * 展示名称（留空时默认取 {@code modelName}）。
     */
    @Size(max = 64, message = "展示名称不能超过 64 个字符")
    private String name;

    /**
     * 模型标识名称（Model ID）。
     */
    @NotBlank(message = "模型标识名称不能为空")
    @Size(max = 128, message = "模型标识名称不能超过 128 个字符")
    private String modelName;

    /**
     * 模型用途：CHAT / EMBEDDING / RERANK。
     */
    @NotBlank(message = "模型用途不能为空")
    private String modelType;

    /**
     * 是否启用该模型。
     */
    private Boolean enabled;

    /**
     * 是否设为同用途默认主模型。
     */
    @JsonProperty("isDefault")
    private Boolean isDefault;

    /**
     * 是否为推理模型（支持思考过程折叠）。
     */
    private Boolean supportsReasoning;

    /**
     * 上下文窗口长度（Token 数，仅 CHAT 类型有效，留空时自动从模型元数据库补全）。
     */
    @Min(value = 512, message = "contextWindow 不能小于 512")
    @Max(value = 10000000, message = "contextWindow 不能超过 10000000")
    private Integer contextWindow;

    /**
     * 单次最大输出 Token 数。
     */
    @Min(value = 1, message = "maxTokens 必须大于 0")
    @Max(value = 2000000, message = "maxTokens 不能超过 2000000")
    private Integer maxTokens;

    /**
     * 默认采样温度。
     */
    @DecimalMin(value = "0.0", message = "temperature 不能小于 0")
    @DecimalMax(value = "2.0", message = "temperature 不能大于 2")
    private BigDecimal temperature;

    /**
     * Embedding 向量维度（仅 EMBEDDING 类型有效）。
     */
    @Min(value = 1, message = "向量维度必须大于 0")
    @Max(value = 8192, message = "向量维度不能超过 8192")
    private Integer embeddingDimensions;

    /**
     * 单个模型备注说明。
     */
    @Size(max = 256, message = "模型备注不能超过 256 个字符")
    private String remark;
}
