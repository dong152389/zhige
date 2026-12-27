package com.zhige.module.doc.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class MoveDocNodeRequest {

    @NotBlank(message = "目标父节点不能为空")
    private String targetParentId;

    @NotNull(message = "目标位置不能为空")
    @Min(value = 0, message = "目标位置不能为负数")
    private Integer targetIndex;
}
