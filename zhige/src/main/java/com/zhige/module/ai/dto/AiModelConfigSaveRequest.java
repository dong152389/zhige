package com.zhige.module.ai.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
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
@Schema(description = "新增或更新 AI 模型配置请求参数")
public class AiModelConfigSaveRequest {

    /**
     * 配置展示名称。
     */
    @Schema(description = "配置展示名称", example = "DeepSeek Chat", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "配置名称不能为空")
    @Size(max = 64, message = "配置名称不能超过 64 个字符")
    private String name;

    /**
     * 模型用途：CHAT / EMBEDDING / RERANK。
     */
    @Schema(description = "模型用途：CHAT（对话）/ EMBEDDING（向量嵌入）/ RERANK（重排）", example = "CHAT", allowableValues = {"CHAT", "EMBEDDING", "RERANK"}, requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "模型用途不能为空")
    private String modelType;

    /**
     * 供应商标识。
     */
    @Schema(description = "供应商标识", example = "deepseek", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "供应商标识不能为空")
    @Size(max = 32, message = "供应商标识不能超过 32 个字符")
    private String provider;

    /**
     * OpenAI 兼容接口根地址。
     */
    @Schema(description = "OpenAI 兼容接口根地址", example = "https://api.deepseek.com/v1", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "接口地址不能为空")
    @Size(max = 256, message = "接口地址不能超过 256 个字符")
    private String baseUrl;

    /**
     * 模型标识名称。
     */
    @Schema(description = "模型标识名称（Model ID）", example = "deepseek-chat", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "模型名称不能为空")
    @Size(max = 128, message = "模型名称不能超过 128 个字符")
    private String modelName;

    /**
     * 明文 API Key（编辑时留空表示保持原有密钥不变；Ollama 等本地模型可为空）。
     */
    @Schema(description = "明文 API Key（编辑时留空表示保持原有密钥不变；Ollama 等本地模型可为空）", example = "sk-xxxxxxxxxxxxxxxx", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 512, message = "API Key 长度不能超过 512 个字符")
    private String apiKey;

    /**
     * 是否启用。
     */
    @Schema(description = "是否启用该模型配置", example = "true", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "启用状态不能为空")
    private Boolean enabled;

    /**
     * 是否设为同类型默认主模型。
     */
    @Schema(description = "是否设为同类型默认主模型", example = "true", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @JsonProperty("isDefault")
    private Boolean isDefault;

    /**
     * 是否为支持思考过程折叠的推理模型。
     */
    @Schema(description = "是否为支持思考过程折叠的推理模型", example = "false", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private Boolean supportsReasoning;

    /**
     * 上下文窗口长度（Token 数，仅 CHAT 类型有效，可留空自动从模型元数据库补全）。
     */
    @Schema(description = "上下文窗口长度（Token 数，仅 CHAT 类型有效，可留空自动从模型元数据库补全）", example = "64000", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Min(value = 512, message = "contextWindow 不能小于 512")
    @Max(value = 10000000, message = "contextWindow 不能超过 10000000")
    private Integer contextWindow;

    /**
     * 单次最大输出 Token 数。
     */
    @Schema(description = "单次最大输出 Token 数", example = "4096", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Min(value = 1, message = "maxTokens 必须大于 0")
    @Max(value = 2000000, message = "maxTokens 不能超过 2000000")
    private Integer maxTokens;

    /**
     * 默认采样温度。
     */
    @Schema(description = "默认采样温度（0.0–2.0）", example = "0.7", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @DecimalMin(value = "0.0", message = "temperature 不能小于 0")
    @DecimalMax(value = "2.0", message = "temperature 不能大于 2")
    private BigDecimal temperature;

    /**
     * Embedding 向量维度（仅 EMBEDDING 类型有效）。
     */
    @Schema(description = "Embedding 向量维度（仅 EMBEDDING 类型有效）", example = "1024", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Min(value = 1, message = "向量维度必须大于 0")
    @Max(value = 8192, message = "向量维度不能超过 8192")
    private Integer embeddingDimensions;

    /**
     * 备注说明。
     */
    @Schema(description = "模型配置备注说明", example = "默认对话模型", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 256, message = "备注不能超过 256 个字符")
    private String remark;
}
