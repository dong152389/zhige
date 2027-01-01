package com.zhige.module.ai.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 拉取上游 AI 渠道可用模型列表的请求参数。
 * <p>
 * 支持直接传入明文 {@code apiKey}，也支持在编辑已有渠道且未重填密钥时通过 {@code sourceModelId}
 * 自动复用数据库中已加密存储的密钥发起上游探测。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiFetchRemoteModelsRequest {

    /**
     * 供应商标识（如 openai / deepseek / ollama / custom）。
     */
    @Size(max = 32, message = "供应商标识不能超过 32 个字符")
    private String provider;

    /**
     * OpenAI 兼容接口根地址。
     */
    @NotBlank(message = "接口地址不能为空")
    @Size(max = 256, message = "接口地址不能超过 256 个字符")
    private String baseUrl;

    /**
     * 可选明文 API Key（留空时若提供了 {@code sourceModelId}，则自动复用该记录的加密密钥）。
     */
    @Size(max = 512, message = "API Key 长度不能超过 512 个字符")
    private String apiKey;

    /**
     * 可选关联模型配置 ID，用于在编辑态密钥留空时回退复用已存储密钥。
     */
    private Long sourceModelId;
}
