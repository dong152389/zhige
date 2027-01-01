package com.zhige.module.ai.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Agent 工具调用步骤视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiToolStepVO {

    private String stepId;
    private String toolName;
    private String label;
    private String summary;
    private String status;
}
