package com.zhige.module.ai.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * 新增或更新 AI 模型配置请求参数。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiModelConfigSaveRequest {

    /**
     * 配置展示名称。
     */
    @NotBlank(message = "配置名称不能为空")
    @Size(max = 64, message = "配置名称不能超过 64 个字符")
    private String name;

    /**
     * 模型用途：CHAT / EMBEDDING / RERANK。
     */
    @NotBlank(message = "模型用途不能为空")
    private String modelType;

    /**
     * 供应商标识。
     */
    @NotBlank(message = "供应商标识不能为空")
    @Size(max = 32, message = "供应商标识不能超过 32 个字符")
    private String provider;

    /**
     * OpenAI 兼容接口根地址。
     */
    @NotBlank(message = "接口地址不能为空")
    @Size(max = 256, message = "接口地址不能超过 256 个字符")
    private String baseUrl;

    /**
     * 模型标识名称。
     */
    @NotBlank(message = "模型名称不能为空")
    @Size(max = 128, message = "模型名称不能超过 128 个字符")
    private String modelName;

    /**
     * 明文 API Key（编辑时留空表示保持原有密钥不变；Ollama 等本地模型可为空）。
     */
    @Size(max = 512, message = "API Key 长度不能超过 512 个字符")
    private String apiKey;

    /**
     * 是否启用。
     */
    @NotNull(message = "启用状态不能为空")
    private Boolean enabled;

    /**
     * 是否设为同类型默认主模型。
     */
    @JsonProperty("isDefault")
    private Boolean isDefault;

    /**
     * 是否为支持思考过程折叠的推理模型。
     */
    private Boolean supportsReasoning;

    /**
     * 上下文窗口长度（Token 数，仅 CHAT 类型有效，可留空自动从模型元数据库补全）。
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
     * 备注说明。
     */
    @Size(max = 256, message = "备注不能超过 256 个字符")
    private String remark;
}
