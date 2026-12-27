package com.zhige.module.doc.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class MoveDocNodeRequest {

    private String targetParentId;

    @NotNull(message = "目标位置不能为空")
    @Min(value = 0, message = "目标位置不能小于 0")
    private Integer targetIndex;
}
