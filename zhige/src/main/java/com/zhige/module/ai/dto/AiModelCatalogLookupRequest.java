package com.zhige.module.ai.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 批量从本地模型元数据库缓存查询上下文长度与最大输出等参数的请求参数。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "批量从本地模型元数据库缓存查询模型参数的请求参数")
public class AiModelCatalogLookupRequest {

    /**
     * 可选供应商标识（如 openai / deepseek / qwen / siliconflow），用于提升匹配精度。
     */
    @Schema(description = "可选供应商标识（如 openai / deepseek / qwen / siliconflow），用于提升匹配精度", example = "openai", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 32, message = "供应商标识不能超过 32 个字符")
    private String provider;

    /**
     * 待查询的模型标识名称列表（最多 200 个）。
     */
    @Schema(description = "待查询的模型标识名称列表（最多 200 个）", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotEmpty(message = "待查询模型列表不能为空")
    @Size(max = 200, message = "单次最多查询 200 个模型")
    private List<String> modelNames;
}
