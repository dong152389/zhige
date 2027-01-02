package com.zhige.module.doc.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 移动目录节点位置与层级请求 DTO。
 */
@Schema(description = "移动目录节点位置与层级请求参数")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MoveDocNodeRequest {

    /**
     * 目标父节点 ID（为空或 0 时移至顶层根目录）。
     */
    @Schema(description = "目标父节点 ID（为空或 0 时移至顶层根目录）", example = "1880000000000000101", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private String targetParentId;

    /**
     * 在目标父节点子节点列表中的插入索引（从 0 开始）。
     */
    @Schema(description = "在目标父节点子节点列表中的插入索引（从 0 开始）", example = "0", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "目标位置不能为空")
    @Min(value = 0, message = "目标位置不能小于 0")
    private Integer targetIndex;
}
