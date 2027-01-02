package com.zhige.module.ai.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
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
@Schema(description = "渠道批量保存请求中的单个模型条目参数")
public class AiChannelModelItemRequest {

    /**
     * 已有模型配置 ID；编辑保留既有模型时传入以维持会话与用量关联，新增模型时为空。
     */
    @Schema(description = "已有模型配置 ID；编辑保留既有模型时传入以维持会话与用量关联，新增模型时为空", example = "1890000000000000001", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private Long id;

    /**
     * 展示名称（留空时默认取 {@code modelName}）。
     */
    @Schema(description = "模型展示名称（留空时默认取 modelName）", example = "GPT-4o Mini", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 64, message = "展示名称不能超过 64 个字符")
    private String name;

    /**
     * 模型标识名称（Model ID）。
     */
    @Schema(description = "模型标识名称（Model ID）", example = "gpt-4o-mini", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "模型标识名称不能为空")
    @Size(max = 128, message = "模型标识名称不能超过 128 个字符")
    private String modelName;

    /**
     * 模型用途：CHAT / EMBEDDING / RERANK。
     */
    @Schema(description = "模型用途：CHAT（对话）/ EMBEDDING（向量嵌入）/ RERANK（重排）", example = "CHAT", allowableValues = {"CHAT", "EMBEDDING", "RERANK"}, requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "模型用途不能为空")
    private String modelType;

    /**
     * 是否启用该模型。
     */
    @Schema(description = "是否启用该模型", example = "true", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private Boolean enabled;

    /**
     * 是否设为同用途默认主模型。
     */
    @Schema(description = "是否设为同用途默认主模型", example = "false", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @JsonProperty("isDefault")
    private Boolean isDefault;

    /**
     * 是否为推理模型（支持思考过程折叠）。
     */
    @Schema(description = "是否为推理模型（支持思考过程折叠）", example = "false", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private Boolean supportsReasoning;

    /**
     * 上下文窗口长度（Token 数，仅 CHAT 类型有效，留空时自动从模型元数据库补全）。
     */
    @Schema(description = "上下文窗口长度（Token 数，仅 CHAT 类型有效，留空时自动从模型元数据库补全）", example = "128000", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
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
     * 单个模型备注说明。
     */
    @Schema(description = "单个模型备注说明", example = "主力对话模型", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 256, message = "模型备注不能超过 256 个字符")
    private String remark;
}
