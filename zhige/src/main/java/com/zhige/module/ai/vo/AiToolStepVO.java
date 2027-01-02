package com.zhige.module.ai.vo;

import io.swagger.v3.oas.annotations.media.Schema;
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
@Schema(description = "Agent 工具调用步骤视图对象")
public class AiToolStepVO {

    /**
     * 工具调用步骤唯一标识。
     */
    @Schema(description = "工具调用步骤唯一标识", example = "step-1")
    private String stepId;

    /**
     * 工具名称：search_knowledge_base / get_note_content / list_notes_by_topic / web_search。
     */
    @Schema(description = "工具名称", example = "search_knowledge_base", allowableValues = {"search_knowledge_base", "get_note_content", "list_notes_by_topic", "web_search"})
    private String toolName;

    /**
     * 步骤中文展示标题。
     */
    @Schema(description = "步骤中文展示标题", example = "检索知识库")
    private String label;

    /**
     * 步骤执行结果摘要。
     */
    @Schema(description = "步骤执行结果摘要", example = "命中 6 个相关文档分块")
    private String summary;

    /**
     * 步骤执行状态：RUNNING / DONE / ERROR。
     */
    @Schema(description = "步骤执行状态：RUNNING（执行中）/ DONE（已完成）/ ERROR（异常）", example = "DONE", allowableValues = {"RUNNING", "DONE", "ERROR"})
    private String status;
}
