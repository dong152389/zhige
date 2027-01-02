package com.zhige.module.ai.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 新建或更新 AI 渠道及其下模型列表的原子保存请求。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "新建或更新 AI 渠道及其下模型列表的原子保存请求")
public class AiChannelSaveRequest {

    /**
     * 原渠道稳定键（编辑已有渠道时传入，用于同步迁移渠道元数据）。
     */
    @Schema(description = "原渠道稳定键（编辑已有渠道时传入，用于同步迁移渠道元数据）", example = "openai_1a2b3c4d", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 64, message = "渠道标识长度非法")
    private String originalChannelKey;

    /**
     * 编辑前该渠道下原有的模型配置 ID 列表，用于计算需更新与移除的模型集合。
     */
    @Schema(description = "编辑前该渠道下原有的模型配置 ID 列表，用于计算需更新与移除的模型集合", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private List<Long> originalModelIds;

    /**
     * 渠道展示名称。
     */
    @Schema(description = "渠道展示名称", example = "OpenAI 官方渠道", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "渠道名称不能为空")
    @Size(max = 64, message = "渠道名称不能超过 64 个字符")
    private String name;

    /**
     * 供应商/协议标识。
     */
    @Schema(description = "供应商/协议标识", example = "openai", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "供应商标识不能为空")
    @Size(max = 32, message = "供应商标识不能超过 32 个字符")
    private String provider;

    /**
     * OpenAI 兼容接口根地址。
     */
    @Schema(description = "OpenAI 兼容接口根地址", example = "https://api.openai.com/v1", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "接口地址不能为空")
    @Size(max = 256, message = "接口地址不能超过 256 个字符")
    private String baseUrl;

    /**
     * 明文 API Key（编辑态留空且未勾选清空时保留原渠道密钥）。
     */
    @Schema(description = "明文 API Key（编辑态留空且未勾选清空时保留原渠道密钥）", example = "sk-xxxxxxxxxxxxxxxx", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 512, message = "API Key 长度不能超过 512 个字符")
    private String apiKey;

    /**
     * 是否主动清空已有 API Key（如从需密钥代理切换为无密钥本地接口时）。
     */
    @Schema(description = "是否主动清空已有 API Key（如从需密钥代理切换为无密钥本地接口时）", example = "false", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private Boolean clearApiKey;

    /**
     * 渠道总启用开关。
     */
    @Schema(description = "渠道总启用开关", example = "true", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "渠道启用状态不能为空")
    private Boolean enabled;

    /**
     * 渠道备注说明。
     */
    @Schema(description = "渠道备注说明", example = "主力推理与向量服务渠道", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    @Size(max = 256, message = "渠道备注不能超过 256 个字符")
    private String remark;

    /**
     * 该渠道下挂载的模型列表（至少 1 个）。
     */
    @Schema(description = "该渠道下挂载的模型列表（至少 1 个，最多 200 个）", requiredMode = Schema.RequiredMode.REQUIRED)
    @Valid
    @NotEmpty(message = "请至少添加或拉取选择一个模型")
    @Size(max = 200, message = "单个渠道最多挂载 200 个模型")
    private List<AiChannelModelItemRequest> models;
}
