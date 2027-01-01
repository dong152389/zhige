package com.zhige.module.ai.dto;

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
public class AiChannelSaveRequest {

    /**
     * 原渠道稳定键（编辑已有渠道时传入，用于同步迁移渠道元数据）。
     */
    @Size(max = 64, message = "渠道标识长度非法")
    private String originalChannelKey;

    /**
     * 编辑前该渠道下原有的模型配置 ID 列表，用于计算需更新与移除的模型集合。
     */
    private List<Long> originalModelIds;

    /**
     * 渠道展示名称。
     */
    @NotBlank(message = "渠道名称不能为空")
    @Size(max = 64, message = "渠道名称不能超过 64 个字符")
    private String name;

    /**
     * 供应商/协议标识。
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
     * 明文 API Key（编辑态留空且未勾选清空时保留原渠道密钥）。
     */
    @Size(max = 512, message = "API Key 长度不能超过 512 个字符")
    private String apiKey;

    /**
     * 是否主动清空已有 API Key（如从需密钥代理切换为无密钥本地接口时）。
     */
    private Boolean clearApiKey;

    /**
     * 渠道总启用开关。
     */
    @NotNull(message = "渠道启用状态不能为空")
    private Boolean enabled;

    /**
     * 渠道备注说明。
     */
    @Size(max = 256, message = "渠道备注不能超过 256 个字符")
    private String remark;

    /**
     * 该渠道下挂载的模型列表（至少 1 个）。
     */
    @Valid
    @NotEmpty(message = "请至少添加或拉取选择一个模型")
    @Size(max = 200, message = "单个渠道最多挂载 200 个模型")
    private List<AiChannelModelItemRequest> models;
}
