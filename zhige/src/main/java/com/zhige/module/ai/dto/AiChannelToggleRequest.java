package com.zhige.module.ai.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 渠道批量启停请求参数。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "渠道批量启停请求参数")
public class AiChannelToggleRequest {

    /**
     * 目标渠道下需切换状态的模型配置 ID 列表。
     */
    @Schema(description = "目标渠道下需切换状态的模型配置 ID 列表", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotEmpty(message = "模型列表不能为空")
    private List<Long> modelIds;

    /**
     * 目标启用状态。
     */
    @Schema(description = "目标启用状态", example = "true", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "启用状态不能为空")
    private Boolean enabled;
}
