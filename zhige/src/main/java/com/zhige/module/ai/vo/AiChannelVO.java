package com.zhige.module.ai.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 管理后台 AI 渠道聚合视图对象（参考 New-API 渠道管理结构）。
 * <p>
 * 将共享同一供应商协议、接口根地址与 API 密钥的模型配置聚合为单一渠道，
 * 严禁泄露任何明文或加密后的 API Key。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "管理后台 AI 渠道聚合视图对象")
public class AiChannelVO {

    /**
     * 渠道稳定标识键（服务端基于协议、地址与密钥哈希计算，非敏感值）。
     */
    @Schema(description = "渠道稳定标识键（服务端基于协议、地址与密钥哈希计算，非敏感值）", example = "openai_1a2b3c4d")
    private String channelKey;

    /**
     * 渠道展示名称。
     */
    @Schema(description = "渠道展示名称", example = "OpenAI 官方渠道")
    private String name;

    /**
     * 供应商/协议标识。
     */
    @Schema(description = "供应商/协议标识", example = "openai")
    private String provider;

    /**
     * 规范化后的 OpenAI 兼容接口根地址。
     */
    @Schema(description = "规范化后的 OpenAI 兼容接口根地址", example = "https://api.openai.com/v1")
    private String baseUrl;

    /**
     * 脱敏展示密钥。
     */
    @Schema(description = "脱敏展示密钥", example = "sk-****abcd")
    private String apiKeyMasked;

    /**
     * 是否已配置 API Key。
     */
    @Schema(description = "是否已配置 API Key", example = "true")
    private boolean hasApiKey;

    /**
     * 渠道是否处于启用状态（存在至少一个已启用模型时为 {@code true}）。
     */
    @Schema(description = "渠道是否处于启用状态（存在至少一个已启用模型时为 true）", example = "true")
    private boolean enabled;

    /**
     * 渠道备注说明。
     */
    @Schema(description = "渠道备注说明", example = "主力推理与向量服务渠道")
    private String remark;

    /**
     * 该渠道挂载的模型总数。
     */
    @Schema(description = "该渠道挂载的模型总数", example = "3")
    private int modelCount;

    /**
     * 该渠道已启用的模型数量。
     */
    @Schema(description = "该渠道已启用的模型数量", example = "2")
    private int enabledModelCount;

    /**
     * 对话模型数量。
     */
    @Schema(description = "对话模型数量", example = "2")
    private int chatCount;

    /**
     * 向量模型数量。
     */
    @Schema(description = "向量模型数量", example = "1")
    private int embeddingCount;

    /**
     * 重排模型数量。
     */
    @Schema(description = "重排模型数量", example = "0")
    private int rerankCount;

    /**
     * 渠道下挂载的模型明细列表。
     */
    @Schema(description = "渠道下挂载的模型明细列表")
    private List<AiModelConfigVO> models;

    /**
     * 最早创建时间。
     */
    @Schema(description = "最早创建时间", example = "2026-04-01T10:00:00")
    private LocalDateTime createdAt;

    /**
     * 最近更新时间。
     */
    @Schema(description = "最近更新时间", example = "2026-04-01T12:30:00")
    private LocalDateTime updatedAt;
}
