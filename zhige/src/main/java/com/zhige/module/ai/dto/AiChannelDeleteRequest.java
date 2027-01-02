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
 * 渠道批量删除请求参数。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "渠道批量删除请求参数")
public class AiChannelDeleteRequest {

    /**
     * 待删除渠道的稳定标识键（用于顺带清理渠道元数据）。
     */
    @Schema(description = "待删除渠道的稳定标识键（用于顺带清理渠道元数据）", example = "openai_1a2b3c4d", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 64, message = "渠道标识长度非法")
    private String channelKey;

    /**
     * 待删除渠道下的全部模型配置 ID 列表。
     */
    @Schema(description = "待删除渠道下的全部模型配置 ID 列表", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotEmpty(message = "待删除模型列表不能为空")
    private List<Long> modelIds;
}
