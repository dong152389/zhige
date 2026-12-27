package com.zhige.module.doc.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 移动目录节点位置与层级请求 DTO。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MoveDocNodeRequest {

    /**
     * 目标父节点 ID（为空或 0 时移至顶层根目录）。
     */
    private String targetParentId;

    /**
     * 在目标父节点子节点列表中的插入索引（从 0 开始）。
     */
    @NotNull(message = "目标位置不能为空")
    @Min(value = 0, message = "目标位置不能小于 0")
    private Integer targetIndex;
}
