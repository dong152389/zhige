package com.zhige.module.ai.vo;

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
public class AiChannelVO {

    /**
     * 渠道稳定标识键（服务端基于协议、地址与密钥哈希计算，非敏感值）。
     */
    private String channelKey;

    /**
     * 渠道展示名称。
     */
    private String name;

    /**
     * 供应商/协议标识。
     */
    private String provider;

    /**
     * 规范化后的 OpenAI 兼容接口根地址。
     */
    private String baseUrl;

    /**
     * 脱敏展示密钥。
     */
    private String apiKeyMasked;

    /**
     * 是否已配置 API Key。
     */
    private boolean hasApiKey;

    /**
     * 渠道是否处于启用状态（存在至少一个已启用模型时为 {@code true}）。
     */
    private boolean enabled;

    /**
     * 渠道备注说明。
     */
    private String remark;

    /**
     * 该渠道挂载的模型总数。
     */
    private int modelCount;

    /**
     * 该渠道已启用的模型数量。
     */
    private int enabledModelCount;

    /**
     * 对话模型数量。
     */
    private int chatCount;

    /**
     * 向量模型数量。
     */
    private int embeddingCount;

    /**
     * 重排模型数量。
     */
    private int rerankCount;

    /**
     * 渠道下挂载的模型明细列表。
     */
    private List<AiModelConfigVO> models;

    /**
     * 最早创建时间。
     */
    private LocalDateTime createdAt;

    /**
     * 最近更新时间。
     */
    private LocalDateTime updatedAt;
}
