package com.zhige.module.ai.vo;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 门户端可选对话模型下拉项视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiChatModelOptionVO {

    private String id;
    private String name;
    private String provider;
    private String modelName;
    private boolean supportsReasoning;

    /**
     * 是否为同类型默认主模型。
     */
    @JsonProperty("isDefault")
    private boolean isDefault;
}
