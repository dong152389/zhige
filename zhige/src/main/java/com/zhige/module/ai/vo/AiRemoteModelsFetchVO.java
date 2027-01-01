package com.zhige.module.ai.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 拉取上游 AI 渠道模型列表的响应视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiRemoteModelsFetchVO {

    /**
     * 实际命中的上游模型列表端点地址。
     */
    private String endpoint;

    /**
     * 本次拉取耗时（毫秒）。
     */
    private long latencyMs;

    /**
     * 拉取并去重排序后的可用模型列表。
     */
    private List<AiRemoteModelItemVO> models;
}
